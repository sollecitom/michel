package sollecitom.michel.commands.codimango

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
 * Invokes the `codimango` CLI to run a T-Bench / SWE-bench trial.
 *
 * The `root` field on each command means each invocation is **self-contained** — the handler
 * holds no global state. Different commands can target different project roots.
 *
 * See [CodimangoInvocation] for the typed payload + parser. Codimango has its own polling
 * lifecycle (run-dir detection + per-trial completion) so it spawns the process directly.
 *
 * Payload fields and event names: see [CodimangoEvents].
 */
class CodimangoCommandHandler(
    private val processRegistry: ProcessRegistry = ProcessRegistry(),
    private val parser: CodimangoCommandParser = CodimangoCommandParser(),
    private val argvBuilder: CodimangoArgvBuilder = CodimangoArgvBuilder(),
    private val aggregateParser: AggregateParser = AggregateParser(),
    private val perTaskLocks: PerKeyLock<String> = PerKeyLock(),
    private val runDirDetectTimeoutMs: Long = CodimangoEvents.DEFAULT_RUN_DIR_DETECT_TIMEOUT_MS,
    private val hardTimeoutMs: Long = CodimangoEvents.DEFAULT_HARD_TIMEOUT_MS,
    private val trialPollIntervalMs: Long = CodimangoEvents.DEFAULT_TRIAL_POLL_INTERVAL_MS,
) : TypedCommandHandler<CodimangoInvocation>() {

    override val type: String = CodimangoEvents.TYPE

    override fun parse(raw: JsonObject): ParseResult<CodimangoInvocation> = parser.parse(raw)

    override fun execute(payload: CodimangoInvocation, command: Command, emitter: EventEmitter): HandlerResult {
        val real = argvBuilder.build(payload, redacted = false)
        if (real.missingEnv.isNotEmpty()) {
            emitter.emit(command.id, CodimangoEvents.ERROR) {
                put("error", "env_passthrough vars not set in Michel's process env: ${real.missingEnv}")
            }
            return HandlerResult.Continue
        }
        val redactedArgv = argvBuilder.build(payload, redacted = true).argv
        emitter.emit(command.id, CodimangoEvents.RUN_STARTING) {
            put(CodimangoEvents.FIELD_ROOT, payload.root.absolutePath)
            put(CodimangoEvents.FIELD_ARGV, buildJsonArray { redactedArgv.forEach { add(it) } })
        }

        // Serialize same-task spawns. Two `codimango bench run` invocations against the same
        // task within the same wall-clock second pick the same `jobs/<timestamp>/` directory
        // and corrupt each other's run state. Different tasks proceed in parallel via the
        // namespace executor pool; only the same task is serialized. Lock acquisition is
        // interruptible so control/cancel still works while waiting.
        return perTaskLocks.withLock(payload.task) {
            runOneTrial(payload, command, emitter, real)
        }
    }

    private fun runOneTrial(
        payload: CodimangoInvocation,
        command: Command,
        emitter: EventEmitter,
        real: CodimangoArgvBuilder.Result,
    ): HandlerResult {
        // Per-command run-dir detector — bound to this command's root.
        val runDirDetector = RunDirDetector(File(payload.root, "jobs"))
        val previousJobs = runDirDetector.snapshot()

        val proc = ProcessBuilder(real.argv)
            .directory(payload.root)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        processRegistry.register(proc)
        try {
            // Belt-and-suspenders: if anything below throws (e.g. InterruptedException from
            // control/cancel propagating through Thread.sleep in pollUntilCompletion), make
            // sure the codimango subprocess is killed before we leave the try block.
            // Cooperates with control/cancel — see commands/control/README.md.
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

            emitter.emit(command.id, CodimangoEvents.RUN_STARTED) {
                put(CodimangoEvents.FIELD_PID, proc.pid())
                put(CodimangoEvents.FIELD_RUN_DIR, "jobs/${runDir.name}")
            }

            pollUntilCompletion(command.id, emitter, runDir, payload.k, started, proc)
            ensureExited(command.id, emitter, proc)

            val durationSec = (System.currentTimeMillis() - started) / 1000
            emitter.emit(command.id, CodimangoEvents.RUN_COMPLETED) {
                put(CodimangoEvents.FIELD_DURATION_SEC, durationSec)
                put(
                    CodimangoEvents.FIELD_CODIMANGO_EXIT,
                    if (proc.isAlive) "alive" else proc.exitValue().toString(),
                )
                aggregateParser.appendTo(this, runDir, payload.root)
            }

            return HandlerResult.Continue
        } finally {
            if (proc.isAlive) proc.destroyForcibly()
            processRegistry.unregister(proc)
        }
    }

    private fun handleEarlyExit(commandId: String, emitter: EventEmitter, proc: Process) {
        if (proc.isAlive) proc.destroyForcibly()
        emitter.emit(commandId, CodimangoEvents.ERROR) {
            val exit = if (proc.isAlive) "still-alive" else proc.exitValue().toString()
            put(
                "error",
                "codimango did not create a run dir within ${runDirDetectTimeoutMs}ms (exit=$exit)",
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
                emitter.emit(commandId, CodimangoEvents.RUN_PROGRESS) {
                    put(CodimangoEvents.FIELD_TRIALS_DONE, done)
                    put(CodimangoEvents.FIELD_TRIALS_TOTAL, expectedTrials)
                    put(CodimangoEvents.FIELD_ELAPSED_SEC, (System.currentTimeMillis() - started) / 1000)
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
            emitter.emit(commandId, CodimangoEvents.WARN) {
                put("warn", "codimango still alive after grace period; terminating")
            }
            proc.destroyForcibly()
        }
    }

    private companion object {
        const val POST_COMPLETE_GRACE_MS = 15_000L
        const val EXIT_GRACE_SEC = 120L
    }
}
