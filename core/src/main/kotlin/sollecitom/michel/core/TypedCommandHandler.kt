package sollecitom.michel.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put

/**
 * Base class for handlers that parse a typed payload before executing. Handles the common
 * "parse → if valid execute, else emit error" scaffolding so each concrete handler can focus
 * on the two domain steps:
 *
 *  - [parse] — turn the raw JSON into a typed [Payload], or report a validation error.
 *  - [execute] — given the parsed payload, do the work and emit progress events.
 *
 * Validation errors are emitted as a `<type>.error` event with `error: <message>` automatically.
 *
 * @param Payload the parsed-payload type for this handler.
 */
abstract class TypedCommandHandler<Payload : Any> : CommandHandler {

    /** Parse the raw payload. Don't throw — return [ParseResult.Invalid] on validation failure. */
    abstract fun parse(raw: JsonObject): ParseResult<Payload>

    /**
     * Execute the validated payload. Emit progress events via [emitter].
     *
     * Public so orchestrator handlers (e.g. `codimango_cloud/run`) can invoke sub-step handlers
     * directly with already-parsed typed payloads, without round-tripping through JSON.
     */
    abstract fun execute(payload: Payload, command: Command, emitter: EventEmitter): HandlerResult

    final override fun handle(command: Command, emitter: EventEmitter): HandlerResult =
        when (val result = parse(command.raw)) {
            is ParseResult.Valid -> execute(result.payload, command, emitter)
            is ParseResult.Invalid -> {
                emitter.emit(command.id, "$type.error") { put("error", result.message) }
                HandlerResult.Continue
            }
        }
}
