package sollecitom.michel.commands.shutdown

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import sollecitom.michel.core.Command
import sollecitom.michel.core.EventEmitter
import sollecitom.michel.core.HandlerResult
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.TypedCommandHandler

/**
 * Stops the Michel main loop cleanly. The only handler that returns [HandlerResult.Stop].
 *
 * Use this from automation that wants to take Michel down without sending a signal:
 *
 *     echo '{"type":"shutdown/now"}' >> michel_input.jsonl
 *
 * After receiving this command, Michel emits `michel.stopping` and exits the run loop. Any
 * in-flight handler invocation completes first (handlers are run synchronously today).
 */
class ShutdownCommandHandler : TypedCommandHandler<Unit>() {

    override val type: String = ShutdownEvents.TYPE

    override fun parse(raw: JsonObject): ParseResult<Unit> = ParseResult.Valid(Unit)

    override fun execute(payload: Unit, command: Command, emitter: EventEmitter): HandlerResult {
        emitter.emit(command.id, ShutdownEvents.STOPPING) {
            put(ShutdownEvents.FIELD_REASON, ShutdownEvents.REASON_COMMAND)
        }
        return HandlerResult.Stop
    }
}

internal object ShutdownEvents {
    const val NAMESPACE = "shutdown"
    const val TYPE = "$NAMESPACE/now"
    const val STOPPING = "michel.stopping"
    const val FIELD_REASON = "reason"
    const val REASON_COMMAND = "shutdown command"
}
