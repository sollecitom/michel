package sollecitom.michel.core.process

import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import sollecitom.michel.core.EventEmitter

/**
 * Reusable scaffolding for handlers that run a subprocess. Emits the standardized event sequence
 * `<eventNamespace>.starting` → `<eventNamespace>.started` → `<eventNamespace>.completed`.
 *
 * Used by `gradle`, `just`, and similar handlers to avoid duplicating the emit boilerplate.
 *
 * @param eventNamespace prefix for events (e.g. `"gradle"`, `"just"`).
 * @param executor the underlying [ProcessExecutor]. Inject one shared instance per app for
 *  testability — the default constructs a fresh executor.
 */
class ProcessCommandRunner(
    private val eventNamespace: String,
    private val executor: ProcessExecutor = ProcessExecutor(),
) {

    /**
     * Run a process and emit the full event triple.
     *
     * @param commandId echoed in all events
     * @param emitter where events are sent
     * @param spec the process to run; the runner adds its own pid-emit hook on top of any
     *  caller-supplied one
     * @param onStartingExtras extra fields to splice into the `<ns>.starting` event payload
     *  (e.g. `cwd`, `argv`, `timeout_sec`)
     */
    fun run(
        commandId: String,
        emitter: EventEmitter,
        spec: ProcessSpec,
        onStartingExtras: JsonObjectBuilder.() -> Unit,
    ): ProcessOutcome {
        emitter.emit(commandId, "$eventNamespace.starting") {
            onStartingExtras()
        }

        val callerOnPid = spec.onPidAvailable
        val outcome = executor.execute(
            spec.copy(
                onPidAvailable = { pid ->
                    emitter.emit(commandId, "$eventNamespace.started") { put("pid", pid) }
                    callerOnPid(pid)
                },
            ),
        )

        emitter.emit(commandId, "$eventNamespace.completed") {
            put("duration_sec", outcome.durationMs / 1000)
            put("timed_out", outcome.timedOut)
            put("exit_code", outcome.exitCode?.toString() ?: "killed")
            put("output_tail_lines", outcome.tail.size)
            put("output_tail", buildJsonArray { outcome.tail.forEach { add(it) } })
        }

        return outcome
    }
}
