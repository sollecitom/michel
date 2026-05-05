package sollecitom.michel.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import sollecitom.michel.core.process.ExecutorRegistry
import sollecitom.michel.core.process.ProcessRegistry
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * The main loop. Polls [reader] for new input lines, dispatches each to the matching handler
 * via [registry], and emits events through [emitter].
 *
 * **Concurrency model.** Each command is dispatched onto an executor selected from
 * [executorRegistry] by command-type namespace. Long-running handlers (codimango/run,
 * harbor/run, ...) run on virtual-thread pools sized per namespace; control commands
 * (`control/cancel`, `control/list_inflight`) and `shutdown/now` get their own always-free
 * executors so they remain responsive even when heavy work is in flight.
 *
 * The main loop itself is single-threaded — its job is just to read input, parse, advance
 * the read cursor, and submit. All actual work runs in the executor pools. When a handler
 * completes, its `whenComplete` advances the per-namespace process cursor.
 *
 * **At-least-once semantics for handlers.** On restart, [progress] computes the gap between
 * each namespace's process cursor and the global read cursor; lines in that gap are
 * re-dispatched. Handlers must be idempotent or accept replay (codimango/harbor handlers
 * create a new run dir each time — non-destructive but wasteful).
 *
 * Lifecycle events:
 *  - `michel.started` (once, at startup, includes pid + allowed types grouped by namespace)
 *  - `michel.replaying` (once, only if the gap is non-empty)
 *  - `cmd_received`   (per command, before dispatch — echoes the raw command)
 *  - `michel.error`   (parse failure, unknown type, or handler exception)
 *  - `michel.stopping`(once, when shutting down)
 */
class Michel(
    private val reader: InputReader,
    private val progress: ProgressTracker,
    private val emitter: EventEmitter,
    private val registry: CommandRegistry,
    private val executorRegistry: ExecutorRegistry = ExecutorRegistry.standard(),
    private val inFlightRegistry: InFlightRegistry = InFlightRegistry(),
    private val stopSignal: StopSignal = StopSignal(),
    private val processRegistry: ProcessRegistry = ProcessRegistry(),
    private val inputFile: File? = null,
    private val pollIntervalMs: Long = 5_000L,
    private val shutdownGracePeriodMs: Long = ProcessRegistry.DEFAULT_GRACE_PERIOD_MS,
) {

    private val json = Json { ignoreUnknownKeys = true }
    private val goodbyeSaid = AtomicBoolean(false)
    private val sigintCount = AtomicInteger(0)

    fun run() {
        emitStartup()
        installShutdownHook()
        installSigintHandler()
        replayUnfinishedLines()

        try {
            while (!stopSignal.isRequested()) {
                val newLines = reader.pollNew()
                for (line in newLines) {
                    progress.advanceRead(line.lineNumber)  // read cursor advances on read
                    if (line.raw.isBlank()) continue
                    processLine(line)
                    if (stopSignal.isRequested()) return
                }
                try {
                    Thread.sleep(pollIntervalMs)
                } catch (_: InterruptedException) {
                    stopSignal.request()
                }
            }
        } finally {
            // Normal exit (shutdown command set the stop signal, or first SIGINT requested
            // drain). Use the drain path: in-flight handlers complete naturally; subprocesses
            // exit on their own. The SIGTERM-via-shutdown-hook path uses hard=true.
            terminateChildrenAndSayGoodbye("normal exit", hard = false)
        }
    }

    /**
     * On startup, re-dispatch any line that was read but didn't get its `markCompleted`
     * persisted before the last shutdown/crash. Per-namespace: a fast namespace's cursor
     * may be far ahead of a slow one's, so only the lines actually unfinished for their
     * namespace are replayed.
     */
    private fun replayUnfinishedLines() {
        if (inputFile == null || !inputFile.exists()) return
        val rawLines = inputFile.readLines()
        val toReplay = progress.computeReplayRange(rawLines, ::extractNamespace)
        if (toReplay.isEmpty()) return

        emitter.emit("", "michel.replaying") {
            put("count", toReplay.size)
            put("lines", buildJsonArray { toReplay.forEach { (n, _) -> add(n) } })
            put("processed_snapshot", buildJsonObject {
                progress.processedSnapshot().forEach { (ns, c) -> put(ns, c) }
            })
        }

        for ((lineNum, raw) in toReplay) {
            processLine(InputLine(lineNumber = lineNum, raw = raw))
        }
    }

    private fun processLine(line: InputLine) {
        val raw: JsonObject = try {
            json.parseToJsonElement(line.raw) as? JsonObject
                ?: throw IllegalArgumentException("not a JSON object")
        } catch (e: Exception) {
            emitter.emit("", "michel.error") {
                put("error", "invalid JSON on line ${line.lineNumber + 1}: ${e.message}")
                put("raw", line.raw.take(200))
            }
            // Even invalid lines need to advance their (synthetic) cursor so we don't
            // re-replay them forever.
            progress.markCompleted("_unparseable", line.lineNumber)
            return
        }

        val command = try {
            Command.parse(raw)
        } catch (e: CommandParseException) {
            emitter.emit("", "michel.error") {
                put("error", "command parse failed on line ${line.lineNumber + 1}: ${e.message}")
                put("raw", line.raw.take(200))
            }
            progress.markCompleted("_unparseable", line.lineNumber)
            return
        }

        val namespace = namespaceOf(command.type)
        val handler = registry.handlerFor(command.type)
        if (handler == null) {
            emitter.emit(command.id, "michel.error") {
                put("error", "unknown command type '${command.type}'")
                put("allowed_types", buildJsonArray { registry.allowedTypes.forEach { add(it) } })
            }
            progress.markCompleted(namespace, line.lineNumber)
            return
        }

        emitter.emit(command.id, "cmd_received") {
            put("cmd_type", command.type)
            put("cmd", command.raw)
        }

        // Dispatch on the namespace's executor; mark completed when done. A failed or
        // cancelled handler still advances the cursor — re-running won't help.
        val executor = executorRegistry.forType(command.type)
        val future = CompletableFuture.runAsync({
            try {
                val result = handler.handle(command, emitter)
                if (result is HandlerResult.Stop) stopSignal.request()
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                emitter.emit(command.id, "${command.type}.cancelled") {
                    put("reason", "interrupted")
                }
            } catch (e: Exception) {
                emitter.emit(command.id, "michel.error") {
                    put("error", "handler '${command.type}' threw: ${e::class.simpleName}: ${e.message}")
                }
            }
        }, executor)
        inFlightRegistry.register(command.id, command.type, future)
        future.whenComplete { _, _ ->
            inFlightRegistry.unregister(command.id)
            progress.markCompleted(namespace, line.lineNumber)
        }
    }

    private fun namespaceOf(type: String): String =
        type.substringBefore('/', missingDelimiterValue = type)

    private fun extractNamespace(rawLine: String): String? = runCatching {
        val parsed = json.parseToJsonElement(rawLine) as? JsonObject ?: return null
        val type = (parsed["type"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return "_unparseable"
        namespaceOf(type)
    }.getOrDefault("_unparseable")

    private fun emitStartup() {
        emitter.emit("", "michel.started") {
            put("pid", ProcessHandle.current().pid())
            put("allowed_types", buildAllowedTypesByNamespace())
        }
    }

    private fun buildAllowedTypesByNamespace() = buildJsonObject {
        val grouped = registry.allowedTypes.groupBy(
            keySelector = { namespaceOf(it) },
            valueTransform = { it.substringAfter('/', missingDelimiterValue = "") },
        )
        for ((namespace, ops) in grouped.toSortedMap()) {
            put(namespace, buildJsonArray {
                ops.filter { it.isNotEmpty() }.sorted().forEach { add(it) }
            })
        }
    }

    private fun installShutdownHook() {
        // Fires on SIGTERM and System.exit. NOT on SIGINT (we install a custom handler for
        // that below — SIGINT becomes drain, not hard stop). SIGTERM is the OS saying "stop
        // now, don't dawdle", so we honor it with the hard cleanup.
        Runtime.getRuntime().addShutdownHook(Thread {
            stopSignal.request()
            try {
                terminateChildrenAndSayGoodbye("JVM shutdown hook", hard = true)
            } catch (_: Throwable) {
                // best-effort — shutdown hooks must not throw
            }
        })
    }

    /**
     * SIGINT handling — first press requests drain, second press hard-stops.
     *
     * Uses sun.misc.Signal because the JDK doesn't expose a public SIGINT-vs-shutdown-hook
     * distinction; without this, SIGINT runs the shutdown hook (= hard stop) immediately.
     * sun.misc.Signal has been stable across JDK versions and works on macOS / Linux. If
     * registration fails (unusual environment), we log and fall back to the default behavior.
     */
    private fun installSigintHandler() {
        runCatching {
            sun.misc.Signal.handle(sun.misc.Signal("INT")) { _ ->
                when (sigintCount.incrementAndGet()) {
                    1 -> {
                        System.err.println("[michel] drain requested. Stopping new dispatch; in-flight handlers will finish. CTRL+C again to hard-stop.")
                        System.err.flush()
                        stopSignal.request()
                        // Main loop exits on next poll iteration; finally block calls
                        // terminateChildrenAndSayGoodbye(hard=false) which awaits in-flight.
                    }
                    else -> {
                        System.err.println("[michel] hard stop")
                        System.err.flush()
                        // Run the hard cleanup off the signal-handler thread so we don't
                        // block signal delivery, then halt. Halt instead of System.exit so
                        // we don't double-fire the shutdown hook (already running cleanup).
                        Thread {
                            runCatching {
                                terminateChildrenAndSayGoodbye("SIGINT hard stop", hard = true)
                            }
                            Runtime.getRuntime().halt(130)  // 128 + SIGINT(2)
                        }.apply { isDaemon = true; name = "michel-hard-stop"; start() }
                    }
                }
            }
        }.onFailure {
            System.err.println("[michel] WARNING: could not install SIGINT handler (${it.message}); CTRL+C will use the JVM shutdown hook (= hard stop).")
            System.err.flush()
        }
    }

    /**
     * Clean shutdown. Idempotent — only the first call does the work.
     *
     * @param hard if `true`: interrupt in-flight handlers, SIGTERM/SIGKILL their subprocesses.
     *   If `false` (drain): let in-flight handlers complete naturally; their finally blocks
     *   destroy any subprocess that's still running. Drains can take as long as the longest
     *   in-flight handler (codimango trial up to ~25 min).
     */
    private fun terminateChildrenAndSayGoodbye(reason: String, hard: Boolean) {
        if (!goodbyeSaid.compareAndSet(false, true)) return
        val terminated: Int
        if (hard) {
            executorRegistry.shutdownNow()
            terminated = processRegistry.terminateAll(shutdownGracePeriodMs)
        } else {
            // Drain: stop accepting new tasks, wait for in-flight to finish.
            executorRegistry.shutdown()
            executorRegistry.awaitTermination(DRAIN_TIMEOUT_MS)
            // No force-termination; subprocesses exited via their handlers' own finally.
            terminated = 0
        }
        runCatching {
            val mode = if (hard) "hard" else "drained"
            System.err.println("[michel] goodbye ($reason; mode=$mode; children_terminated=$terminated)")
            System.err.flush()
        }
        runCatching {
            emitter.emit("", "michel.stopping") {
                put("reason", reason)
                put("message", "goodbye")
                put("hard", hard)
                put("children_terminated", terminated)
            }
        }
    }

    private companion object {
        /** Drain budget: longer than the slowest in-flight handler (codimango k=5 ≈ 25 min). */
        const val DRAIN_TIMEOUT_MS: Long = 60 * 60 * 1000L
    }
}
