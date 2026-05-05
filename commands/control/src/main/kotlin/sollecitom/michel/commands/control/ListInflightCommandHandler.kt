package sollecitom.michel.commands.control

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import sollecitom.michel.core.Command
import sollecitom.michel.core.EventEmitter
import sollecitom.michel.core.HandlerResult
import sollecitom.michel.core.InFlightRegistry
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.TypedCommandHandler

/**
 * Snapshots the currently-running commands. Useful before issuing `control/cancel` to
 * confirm the target id is actually in flight.
 *
 * Emits `control/list_inflight.snapshot` with `inflight: [{id, type}]`. Empty array if
 * nothing is running.
 */
class ListInflightCommandHandler(
    private val inFlightRegistry: InFlightRegistry,
) : TypedCommandHandler<Unit>() {

    override val type: String = ControlEvents.TYPE_LIST_INFLIGHT

    override fun parse(raw: JsonObject): ParseResult<Unit> = ParseResult.Valid(Unit)

    override fun execute(payload: Unit, command: Command, emitter: EventEmitter): HandlerResult {
        val snapshot = inFlightRegistry.snapshot()
        emitter.emit(command.id, "$type.snapshot") {
            put(ControlEvents.FIELD_INFLIGHT, buildJsonArray {
                for ((id, entry) in snapshot) {
                    add(buildJsonObject {
                        put("id", id)
                        put(ControlEvents.FIELD_TYPE, entry.type)
                    })
                }
            })
        }
        return HandlerResult.Continue
    }
}
