package sollecitom.michel.commands.harbor

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import sollecitom.michel.core.Command
import sollecitom.michel.core.EventEmitter
import sollecitom.michel.core.HandlerResult
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.TypedCommandHandler
import sollecitom.michel.core.process.PerKeyLock
import sollecitom.michel.core.process.ProcessRegistry
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Invokes the `harbor` CLI to run an SWE-bench trial.
 *
 * The `root` field on each command means each invocation is **self-contained** — the handler
 * holds no global state. Different commands can target different project roots.
 *
 * See [HarborInvocation] for the typed payload + parser. Harbor doesn't fit the standard
 * [sollecitom.michel.core.process.ProcessCommandRunner] template — it has its own polling
 * lifecycle (run-dir detection + per-trial completion) — so it spawns the process directly.
 *
 * Payload fields and event names: see [HarborEvents].
 */
class HarborCommandHandler(
    private val processRegistry: ProcessRegistry = ProcessRegistry(),
    private val parser: HarborCommandParser = HarborCommandParser(),
    private val argvBuilder: HarborArgvBuilder = HarborArgvBuilder(File(DEFAULT_FORCE_BUILD_CONFIG_PATH)),
    private val aggregateParser: AggregateParser = AggregateParser(),
    private val perTaskLocks: PerKeyLock<String> = PerKeyLock(),
    private val runDirDetectTimeoutMs: Long = HarborEvents.DEFAULT_RUN_DIR_DETECT_TIMEOUT_MS,
    private val hardTimeoutMs: Long = HarborEvents.DEFAULT_HARD_TIMEOUT_MS,
    private val trialPollIntervalMs: Long = HarborEvents.DEFAULT_TRIAL_POLL_INTERVAL_MS,
) : TypedCommandHandler<HarborInvocation>() {

    override val type: String = HarborEvents.TYPE

    override fun parse(raw: JsonObject): ParseResult<HarborInvocation> = parser.parse(raw)

    override fun execute(payload: HarborInvocation, command: Command, emitter: EventEmitter): HandlerResult {
        val argv = argvBuilder.build(payload)
        emitter.emit(command.id, HarborEvents.RUN_STARTING) {
            put(HarborEvents.FIELD_ROOT, payload.root.absolutePath)
            put(HarborEvents.FIELD_ARGV, buildJsonArray { argv.forEach { add(it) } })
        }

        // Serialize same-task spawns. Two harbor invocations against the same task within the
        // same wall-clock second pick the same `jobs/<timestamp>/` directory and corrupt each
        // other's run state. Different tasks proceed in parallel; only the same task is
        // serialized. Lock acquisition is interruptible so control/cancel still works.
        return perTaskLocks.withLock(payload.task) {
            runOneTrial(payload, command, emitter, argv)
        }
    }

    private fun runOneTrial(
        payload: HarborInvocation,
        command: Command,
        emitter: EventEmitter,
        argv: List<String>,
    ): HandlerResult {
        // Per-command run-dir detector — bound to this command's root.
        val runDirDetector = RunDirDetector(File(payload.root, "jobs"))
        val previousJobs = runDirDetector.snapshot()

        val proc = ProcessBuilder(argv)
            .directory(payload.root)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        processRegistry.register(proc)
        try {
            val started = System.currentTimeMillis()

            val runDir = runDirDetector.waitForNewDir(
                previous = previousJobs,
                timeoutMs = runDirDetectTimeoutMs,
                isProcessAlive = { proc.isAlive },
            )
            if (runDir == null) {
                handleEarlyExit(command.id, emitter, proc)
                return HandlerResult.Continue
            }

            emitter.emit(command.id, HarborEvents.RUN_STARTED) {
                put(HarborEvents.FIELD_PID, proc.pid())
                put(HarborEvents.FIELD_RUN_DIR, "jobs/${runDir.name}")
            }

            pollUntilCompletion(command.id, emitter, runDir, payload.k, started, proc)
            ensureExited(command.id, emitter, proc)

            val durationSec = (System.currentTimeMillis() - started) / 1000
            emitter.emit(command.id, HarborEvents.RUN_COMPLETED) {
                put(HarborEvents.FIELD_DURATION_SEC, durationSec)
                put(
                    HarborEvents.FIELD_HARBOR_EXIT,
                    if (proc.isAlive) "alive" else proc.exitValue().toString(),
                )
                aggregateParser.appendTo(this, runDir, payload.root)
            }

            return HandlerResult.Continue
        } finally {
            // Cooperates with control/cancel — kill the harbor subprocess if anything in the
            // poll loop threw (e.g. InterruptedException), so it doesn't outlive the handler.
            if (proc.isAlive) proc.destroyForcibly()
            processRegistry.unregister(proc)
        }
    }

    private fun handleEarlyExit(commandId: String, emitter: EventEmitter, proc: Process) {
        if (proc.isAlive) proc.destroyForcibly()
        emitter.emit(commandId, HarborEvents.ERROR) {
            val exit = if (proc.isAlive) "still-alive" else proc.exitValue().toString()
            put(
                "error",
                "harbor did not create a run dir within ${runDirDetectTimeoutMs}ms (exit=$exit)",
            )
        }
    }

    private fun pollUntilCompletion(
        commandId: String,
        emitter: EventEmitter,
        runDir: File,
        expectedTrials: Int,
        started: Long,
        proc: Process,
    ) {
        val hardDeadline = started + hardTimeoutMs
        var lastReportedDone = -1
        while (System.currentTimeMillis() < hardDeadline) {
            if (!proc.isAlive) break
            val done = countCompletedTrials(runDir)
            if (done != lastReportedDone) {
                emitter.emit(commandId, HarborEvents.RUN_PROGRESS) {
                    put(HarborEvents.FIELD_TRIALS_DONE, done)
                    put(HarborEvents.FIELD_TRIALS_TOTAL, expectedTrials)
                    put(HarborEvents.FIELD_ELAPSED_SEC, (System.currentTimeMillis() - started) / 1000)
                }
                lastReportedDone = done
            }
            if (done >= expectedTrials) {
                Thread.sleep(POST_COMPLETE_GRACE_MS)
                break
            }
            Thread.sleep(trialPollIntervalMs)
        }
    }

    private fun countCompletedTrials(runDir: File): Int =
        runDir.listFiles { f -> f.isDirectory && "__" in f.name }
            ?.count { File(it, "result.json").exists() }
            ?: 0

    private fun ensureExited(commandId: String, emitter: EventEmitter, proc: Process) {
        if (!proc.isAlive) return
        if (!proc.waitFor(EXIT_GRACE_SEC, TimeUnit.SECONDS)) {
            emitter.emit(commandId, HarborEvents.WARN) {
                put("warn", "harbor still alive after grace period; terminating")
            }
            proc.destroyForcibly()
        }
    }

    private companion object {
        const val DEFAULT_FORCE_BUILD_CONFIG_PATH = "/tmp/michel_harbor_force_build.json"
        const val POST_COMPLETE_GRACE_MS = 15_000L
        const val EXIT_GRACE_SEC = 120L
    }
}
