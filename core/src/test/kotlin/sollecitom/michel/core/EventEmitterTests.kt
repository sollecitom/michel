package sollecitom.michel.core

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsSubList
import assertk.assertions.doesNotContain
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.test.Test

class EventEmitterTests {

    @TempDir lateinit var tmp: Path

    private val json = Json

    @Test
    fun `appends one JSON object per line with required fields`() {
        val out = File(tmp.toFile(), "out.jsonl")
        val emitter = JsonlEventEmitter(out)

        emitter.emit("cmd-1", "noop.ack") { put("echo", "hi") }
        emitter.emit("", "michel.started") { put("pid", 42) }

        val lines = out.readLines()
        assertThat(lines).hasSize(2)

        val first = json.parseToJsonElement(lines[0]).jsonObject
        assertThat(first["type"]?.jsonPrimitive?.contentOrNull).isEqualTo("noop.ack")
        assertThat(first["id"]?.jsonPrimitive?.contentOrNull).isEqualTo("cmd-1")
        assertThat(first["echo"]?.jsonPrimitive?.contentOrNull).isEqualTo("hi")

        // empty id is omitted, not serialized as ""
        val second = json.parseToJsonElement(lines[1]).jsonObject
        assertThat(second.containsKey("id")).isEqualTo(false)
        assertThat(second["type"]?.jsonPrimitive?.contentOrNull).isEqualTo("michel.started")
    }

    @Test
    fun `reserved keys cannot be overridden by handler-supplied data`() {
        val out = File(tmp.toFile(), "out.jsonl")
        val emitter = JsonlEventEmitter(out)

        emitter.emit("cmd-x", "real.type") {
            put("type", "FAKE")           // attempt override — should be dropped
            put("id", "FAKE-ID")          // same
            put("ts", "1970-01-01")       // same
            put("legitimate", "kept")     // non-reserved — should appear
        }

        val parsed = json.parseToJsonElement(out.readText().trim()).jsonObject
        assertThat(parsed["type"]?.jsonPrimitive?.contentOrNull).isEqualTo("real.type")
        assertThat(parsed["id"]?.jsonPrimitive?.contentOrNull).isEqualTo("cmd-x")
        assertThat(parsed["legitimate"]?.jsonPrimitive?.contentOrNull).isEqualTo("kept")
        // ts is whatever the emitter produced (Instant.now), NOT the override
        assertThat(parsed["ts"]?.jsonPrimitive?.contentOrNull ?: "").doesNotContain("1970")
    }
}
