package sollecitom.michel.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import sollecitom.michel.core.process.ProcessRegistry
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The main loop. Polls [reader] for new input lines, dispatches each to the matching handler
 * via [registry], and emits events through [emitter].
 *
 * Lifecycle events:
 *  - `michel.started` (once, at startup, includes pid + allowed command types)
 *  - `cmd_received`   (per command, before dispatch — echoes the raw command)
 *  - `michel.error`   (parse failure, unknown type, or handler exception)
 *  - `michel.stopping`(once, when shutting down — via shutdown command or JVM hook)
 *
 * Each command's own progress events come from its handler and use the `<type>.*` namespace.
 *
 * The cursor is advanced **before** dispatch so a mid-command crash doesn't replay the same
 * command on restart. If you want at-least-once semantics, redesign — current behavior is
 * at-most-once dispatch (the safer default for side-effecting commands).
 */
class Michel(
    private val reader: InputReader,
    private val cursor: Cursor,
    private val emitter: EventEmitter,
    private val registry: CommandRegistry,
    private val processRegistry: ProcessRegistry = ProcessRegistry(),
    private val pollIntervalMs: Long = 5_000L,
    private val shutdownGracePeriodMs: Long = ProcessRegistry.DEFAULT_GRACE_PERIOD_MS,
) {

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var running = true
    private val goodbyeSaid = AtomicBoolean(false)

    fun run() {
        emitStartup()
        installShutdownHook()

        try {
            while (running) {
                val newLines = reader.pollNew()
                for (line in newLines) {
                    cursor.write(line.lineNumber + 1)  // advance BEFORE handling
                    if (line.raw.isBlank()) continue
                    processLine(line)
                    if (!running) return
                }
                try {
                    Thread.sleep(pollIntervalMs)
                } catch (_: InterruptedException) {
                    running = false
                }
            }
        } finally {
            // Normal exit (shutdown command or running=false set elsewhere). Children spawned
            // by handlers get a graceful SIGTERM → wait → SIGKILL. The JVM shutdown hook below
            // covers the SIGINT/SIGTERM (CTRL+C) path.
            terminateChildrenAndSayGoodbye("normal exit")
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
            return
        }

        val command = try {
            Command.parse(raw)
        } catch (e: CommandParseException) {
            emitter.emit("", "michel.error") {
                put("error", "command parse failed on line ${line.lineNumber + 1}: ${e.message}")
                put("raw", line.raw.take(200))
            }
            return
        }

        val handler = registry.handlerFor(command.type)
        if (handler == null) {
            emitter.emit(command.id, "michel.error") {
                put("error", "unknown command type '${command.type}'")
                put("allowed_types", buildJsonArray { registry.allowedTypes.forEach { add(it) } })
            }
            return
        }

        emitter.emit(command.id, "cmd_received") {
            put("cmd_type", command.type)
            put("cmd", command.raw)  // nested under 'cmd' so command's own 'type'/'id' don't collide
        }

        val result = try {
            handler.handle(command, emitter)
        } catch (e: Exception) {
            emitter.emit(command.id, "michel.error") {
                put("error", "handler '${command.type}' threw: ${e::class.simpleName}: ${e.message}")
            }
            HandlerResult.Continue
        }

        if (result is HandlerResult.Stop) {
            running = false
        }
    }

    private fun emitStartup() {
        emitter.emit("", "michel.started") {
            put("pid", ProcessHandle.current().pid())
            put("allowed_types", buildAllowedTypesByNamespace())
        }
    }

    /**
     * Group registered command types by their `<namespace>/<operation>` prefix so the
     * `allowed_types` field reads as `{noop:["ack"], codimango_cloud:["push","watch",...]}`
     * instead of a flat list with the namespace repeated on every entry.
     *
     * Types without a `/` (legacy / single-token) appear as `{<type>: []}`.
     */
    private fun buildAllowedTypesByNamespace() = buildJsonObject {
        val grouped = registry.allowedTypes.groupBy(
            keySelector = { it.substringBefore('/', missingDelimiterValue = it) },
            valueTransform = { it.substringAfter('/', missingDelimiterValue = "") },
        )
        for ((namespace, ops) in grouped.toSortedMap()) {
            put(namespace, buildJsonArray {
                ops.filter { it.isNotEmpty() }.sorted().forEach { add(it) }
            })
        }
    }

    private fun installShutdownHook() {
        Runtime.getRuntime().addShutdownHook(Thread {
            running = false  // wake the main loop if it's polling
            try {
                terminateChildrenAndSayGoodbye("JVM shutdown hook")
            } catch (_: Throwable) {
                // best-effort — shutdown hooks must not throw
            }
        })
    }

    /**
     * Idempotent goodbye + child cleanup. Both `run()`'s finally block and the JVM shutdown
     * hook call this; the first call wins (terminates children, emits goodbye, prints to
     * stderr), subsequent calls return immediately.
     */
    private fun terminateChildrenAndSayGoodbye(reason: String) {
        if (!goodbyeSaid.compareAndSet(false, true)) return
        val terminated = processRegistry.terminateAll(shutdownGracePeriodMs)
        // Visible goodbye on the controlling terminal — handy when the user CTRL+C's
        // interactively and doesn't want to grep the JSONL log. Flush explicitly because
        // System.err is buffered when stderr isn't a TTY (gradle wrapper, pipes), and the
        // JVM may exit before an auto-flush would happen.
        runCatching {
            System.err.println("[michel] goodbye ($reason; children_terminated=$terminated)")
            System.err.flush()
        }
        runCatching {
            emitter.emit("", "michel.stopping") {
                put("reason", reason)
                put("message", "goodbye")
                put("children_terminated", terminated)
            }
        }
    }
}

