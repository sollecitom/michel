package sollecitom.michel.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * A parsed command from the input log.
 *
 * @property id User-supplied identifier (or "anon" if absent). Echoed in all events emitted for this command.
 * @property type Dispatch key — selects the [CommandHandler]. Must match a registered handler's [CommandHandler.type].
 * @property raw The full JSON object as received. Handlers parse their own typed payloads from this.
 */
data class Command(
    val id: String,
    val type: String,
    val raw: JsonObject,
) {
    companion object {
        /**
         * Parses a command from a raw JSON object. Requires `type` to be a non-empty string.
         * `id` defaults to "anon" if missing.
         *
         * @throws CommandParseException if `type` is missing or not a string
         */
        fun parse(raw: JsonObject): Command {
            val type = raw["type"]?.jsonPrimitive?.contentOrNull
                ?: throw CommandParseException("missing or non-string 'type' field")
            val id = raw["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "anon"
            return Command(id = id, type = type, raw = raw)
        }
    }
}

class CommandParseException(message: String) : RuntimeException(message)
