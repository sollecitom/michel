package sollecitom.michel.commands.control

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import sollecitom.michel.core.Command
import sollecitom.michel.core.EventEmitter
import sollecitom.michel.core.HandlerResult
import sollecitom.michel.core.InFlightRegistry
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.TypedCommandHandler
import sollecitom.michel.core.parsing.str

/**
 * Cancels an in-flight command identified by [CancelInvocation.targetId].
 *
 * Calls `.cancel(true)` on the target's `CompletableFuture`, which sends a thread interrupt
 * to the handler's virtual thread. The handler's `Thread.sleep` / `proc.waitFor` poll loops
 * exit on InterruptedException, the handler's finally block runs (destroying any subprocess
 * via the ProcessRegistry), and the handler emits a `<type>.cancelled` event.
 *
 * Idempotent in spirit: if the target isn't in flight (already completed, never existed,
 * already cancelled), the cancel emits an `error` and returns. The actual `cancel(true)`
 * call returns false in that case; we report it.
 */
class CancelCommandHandler(
    private val inFlightRegistry: InFlightRegistry,
) : TypedCommandHandler<CancelInvocation>() {

    override val type: String = ControlEvents.TYPE_CANCEL

    override fun parse(raw: JsonObject): ParseResult<CancelInvocation> {
        val targetId = raw.str(ControlEvents.FIELD_TARGET_ID)?.trim()
            ?: return ParseResult.Invalid("missing '${ControlEvents.FIELD_TARGET_ID}'")
        if (targetId.isBlank()) {
            return ParseResult.Invalid("'${ControlEvents.FIELD_TARGET_ID}' must not be blank")
        }
        return ParseResult.Valid(CancelInvocation(targetId))
    }

    override fun execute(payload: CancelInvocation, command: Command, emitter: EventEmitter): HandlerResult {
        val entry = inFlightRegistry.get(payload.targetId)
        if (entry == null) {
            emitter.emit(command.id, "$type.error") {
                put("error", "no in-flight command with id '${payload.targetId}' (already completed, never existed, or never reached this Michel)")
            }
            return HandlerResult.Continue
        }
        val cancelled = entry.future.cancel(true)
        emitter.emit(command.id, "$type.requested") {
            put(ControlEvents.FIELD_TARGET_ID, payload.targetId)
            put(ControlEvents.FIELD_TYPE, entry.type)
            put(ControlEvents.FIELD_CANCELLED, cancelled)
            put(ControlEvents.FIELD_REASON, "interrupt requested via control/cancel")
        }
        return HandlerResult.Continue
    }
}

data class CancelInvocation(val targetId: String)
