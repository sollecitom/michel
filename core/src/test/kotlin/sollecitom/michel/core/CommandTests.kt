package sollecitom.michel.core

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsString
import assertk.assertions.hasMessage
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test

class CommandTests {

    private val json = Json

    @Test
    fun `parses id type and preserves raw payload`() {
        val raw = json.parseToJsonElement("""{"id":"x-1","type":"noop","extra":42}""").jsonObject

        val command = Command.parse(raw)

        assertThat(command.id).isEqualTo("x-1")
        assertThat(command.type).isEqualTo("noop")
        assertThat(command.raw).isEqualTo(raw)
    }

    @Test
    fun `id defaults to anon when missing`() {
        val raw = json.parseToJsonElement("""{"type":"noop"}""").jsonObject

        val command = Command.parse(raw)

        assertThat(command.id).isEqualTo("anon")
    }

    @Test
    fun `id defaults to anon when blank`() {
        val raw = json.parseToJsonElement("""{"id":"","type":"noop"}""").jsonObject

        val command = Command.parse(raw)

        assertThat(command.id).isEqualTo("anon")
    }

    @Test
    fun `throws when type missing`() {
        val raw = json.parseToJsonElement("""{"id":"x-1"}""").jsonObject

        assertFailure { Command.parse(raw) }
            .isInstanceOf(CommandParseException::class)
            .hasMessage("missing or non-string 'type' field")
    }

    @Test
    fun `throws when type is not a string`() {
        val raw = json.parseToJsonElement("""{"id":"x-1","type":42}""").jsonObject

        assertFailure { Command.parse(raw) }
            .isInstanceOf(CommandParseException::class)
            .given { e -> assertThat(e.message ?: "").containsString("non-string 'type'") }
    }
}
