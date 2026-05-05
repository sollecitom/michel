package sollecitom.michel.commands.noop

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import sollecitom.michel.core.Command
import sollecitom.michel.core.EventEmitter
import sollecitom.michel.core.HandlerResult
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.TypedCommandHandler

/**
 * Acknowledges the command and returns. Useful as a heartbeat: append `{"id":"x","type":"noop/ack"}`
 * to the input log and confirm Michel is alive when the matching `noop.ack` event appears in the
 * output log.
 *
 * Payload: any JSON (echoed back in the ack event).
 */
class NoopCommandHandler : TypedCommandHandler<NoopPayload>() {

    override val type: String = NoopEvents.TYPE

    override fun parse(raw: JsonObject): ParseResult<NoopPayload> = ParseResult.Valid(NoopPayload(raw))

    override fun execute(payload: NoopPayload, command: Command, emitter: EventEmitter): HandlerResult {
        emitter.emit(command.id, NoopEvents.ACK) {
            put(NoopEvents.FIELD_ECHO, payload.echo)
        }
        return HandlerResult.Continue
    }
}

/** The whole raw JSON of the command, echoed in the ack event. */
data class NoopPayload(val echo: JsonObject)

internal object NoopEvents {
    const val NAMESPACE = "noop"
    const val TYPE = "$NAMESPACE/ack"
    const val ACK = "$TYPE.ack"
    const val FIELD_ECHO = "echo"
}
