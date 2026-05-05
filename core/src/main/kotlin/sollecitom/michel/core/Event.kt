package sollecitom.michel.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import java.time.Instant

/**
 * An event emitted to the output log.
 *
 * Events use a flat shape with three required fields (`ts`, `type`, optional `id`) and a free-form
 * payload object. Event types should be **namespaced by command type** (e.g. `harbor.run_started`,
 * `gradle.completed`, `noop.ack`) to avoid collisions across handlers. Runtime events emitted by the
 * Michel main loop itself use the `michel.*` namespace (`michel.started`, `michel.error`, etc.).
 *
 * @property id Echoes the originating command's id. Empty for runtime events not tied to a command.
 * @property type Event kind — namespaced by handler.
 * @property data Free-form payload. Handlers are free to structure this however they like.
 * @property ts Wall-clock instant when the event was constructed.
 */
data class Event(
    val id: String,
    val type: String,
    val data: JsonObject = JsonObject(emptyMap()),
    val ts: Instant = Instant.now(),
)

/**
 * Convenience builder so handlers can write `event(id, "harbor.started") { put("pid", pid) }`
 * instead of constructing JsonObject manually.
 */
fun event(id: String, type: String, build: JsonObjectBuilder.() -> Unit = {}): Event =
    Event(id = id, type = type, data = buildJsonObject(build))
