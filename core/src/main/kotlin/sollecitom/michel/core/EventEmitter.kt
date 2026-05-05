package sollecitom.michel.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

/**
 * Sink for events. Handlers receive an [EventEmitter] and call [emit] to publish observable
 * progress. The default implementation appends JSONL to a file; alternative implementations can
 * forward to network sinks, hold events in memory for tests, etc.
 */
interface EventEmitter {

    fun emit(event: Event)

    /** Convenience overload mirroring the [event] builder. */
    fun emit(id: String, type: String, build: JsonObjectBuilder.() -> Unit = {}) {
        emit(event(id = id, type = type, build = build))
    }
}

/**
 * Appends events to a JSONL file (one JSON object per line). Thread-safe via a synchronized
 * write block; safe for use from handler-spawned reader threads. Mirrors each event to stderr
 * with a `[michel]` prefix for live tailing during development.
 */
class JsonlEventEmitter(private val outputFile: File) : EventEmitter {

    private val lock = Any()
    private val json = Json { encodeDefaults = false; prettyPrint = false }

    override fun emit(event: Event) {
        val obj = buildJsonObject {
            put("ts", event.ts.toString())
            if (event.id.isNotEmpty()) put("id", event.id)
            put("type", event.type)
            // Reserved keys (ts, type, id) cannot be overridden by handler-supplied data.
            // Other keys are spliced onto the event for backward compatibility with the
            // flat-JSONL convention used by event-tailing tools.
            event.data.forEach { (key, value) ->
                if (key !in RESERVED_KEYS) put(key, value)
            }
        }
        val line = json.encodeToString(JsonObject.serializer(), obj)
        synchronized(lock) {
            outputFile.appendText(line + "\n")
            System.err.println("[michel] $line")
        }
    }

    private companion object {
        val RESERVED_KEYS = setOf("ts", "type", "id")
    }
}
