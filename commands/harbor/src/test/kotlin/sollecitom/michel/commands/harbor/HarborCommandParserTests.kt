package sollecitom.michel.commands.harbor

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir
import sollecitom.michel.core.ParseResult
import java.io.File
import java.nio.file.Path
import kotlin.test.Test

class HarborCommandParserTests {

    @TempDir lateinit var tmp: Path

    private val json = Json
    private val parser = HarborCommandParser()

    @Test
    fun `parses minimal valid payload with default agent`() {
        val root = rootWithTask("kafka_x")
        val raw = json.parseToJsonElement("""{"root":"$root","task":"kafka_x"}""").jsonObject

        val payload = (parser.parse(raw) as ParseResult.Valid).payload

        assertThat(payload.task).isEqualTo("kafka_x")
        assertThat(payload.agent).isEqualTo(HarborEvents.DEFAULT_AGENT)
        assertThat(payload.k).isEqualTo(HarborEvents.DEFAULT_K)
        assertThat(payload.n).isEqualTo(HarborEvents.DEFAULT_N)
        assertThat(payload.forceBuild).isEqualTo(false)
    }

    @Test
    fun `parses full payload`() {
        val root = rootWithTask("t1")
        val raw = json.parseToJsonElement(
            """{"root":"$root","task":"t1","agent":"terminus-2","model":"openai/sonnet",
               "k":5,"n":5,"force_build":true,
               "agent_kwargs":{"max_tokens":"8192"}}""",
        ).jsonObject

        val payload = (parser.parse(raw) as ParseResult.Valid).payload

        assertThat(payload.agent).isEqualTo("terminus-2")
        assertThat(payload.model).isEqualTo("openai/sonnet")
        assertThat(payload.k).isEqualTo(5)
        assertThat(payload.n).isEqualTo(5)
        assertThat(payload.forceBuild).isEqualTo(true)
        assertThat(payload.agentKwargs).isEqualTo(mapOf("max_tokens" to "8192"))
    }

    @Test
    fun `rejects missing root`() {
        val raw = json.parseToJsonElement("""{"task":"t"}""").jsonObject
        assertInvalid(parser.parse(raw), "missing 'root'")
    }

    @Test
    fun `rejects root that is not a directory`() {
        val raw = json.parseToJsonElement("""{"root":"/does/not/exist","task":"t"}""").jsonObject
        assertInvalid(parser.parse(raw), "not a directory")
    }

    @Test
    fun `rejects missing task`() {
        val root = rootWithTask("kept")  // root is a dir, but no task field
        val raw = json.parseToJsonElement("""{"root":"$root"}""").jsonObject
        assertInvalid(parser.parse(raw), "missing 'task'")
    }

    @Test
    fun `rejects task that does not exist under root`() {
        val root = rootWithTask("present")
        val raw = json.parseToJsonElement("""{"root":"$root","task":"absent"}""").jsonObject
        assertInvalid(parser.parse(raw), "task folder does not exist")
    }

    @Test
    fun `rejects unknown agent`() {
        val root = rootWithTask("t")
        val raw = json.parseToJsonElement("""{"root":"$root","task":"t","agent":"bogus"}""").jsonObject
        assertInvalid(parser.parse(raw), "agent must be one of")
    }

    @Test
    fun `rejects k out of range`() {
        val root = rootWithTask("t")
        val raw = json.parseToJsonElement("""{"root":"$root","task":"t","k":0}""").jsonObject
        assertInvalid(parser.parse(raw), "k must be 1..")
    }

    @Test
    fun `rejects n out of range`() {
        val root = rootWithTask("t")
        val raw = json.parseToJsonElement("""{"root":"$root","task":"t","n":99}""").jsonObject
        assertInvalid(parser.parse(raw), "n must be 1..")
    }

    private fun rootWithTask(taskName: String): File {
        val root = File(tmp.toFile(), "swebench").apply { mkdirs() }.canonicalFile
        File(root, taskName).mkdirs()
        return root
    }

    private fun assertInvalid(result: ParseResult<HarborInvocation>, fragment: String) {
        assertThat(result).isInstanceOf(ParseResult.Invalid::class)
        val message = (result as ParseResult.Invalid).message
        assertThat(message).contains(fragment)
    }
}
