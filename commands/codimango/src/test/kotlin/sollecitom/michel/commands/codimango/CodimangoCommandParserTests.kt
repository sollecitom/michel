package sollecitom.michel.commands.codimango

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

class CodimangoCommandParserTests {

    @TempDir lateinit var tmp: Path

    private val json = Json
    private val parser = CodimangoCommandParser()

    @Test
    fun `parses minimal valid payload with default agent and environment_type`() {
        val root = rootWithTask("kafka_x")
        val raw = json.parseToJsonElement("""{"root":"$root","task":"kafka_x"}""").jsonObject

        val payload = (parser.parse(raw) as ParseResult.Valid).payload

        assertThat(payload.task).isEqualTo("kafka_x")
        assertThat(payload.agent).isEqualTo(CodimangoEvents.DEFAULT_AGENT)
        assertThat(payload.k).isEqualTo(CodimangoEvents.DEFAULT_K)
        assertThat(payload.environmentType).isEqualTo(CodimangoEvents.DEFAULT_ENVIRONMENT_TYPE)
        assertThat(payload.forceRebuild).isEqualTo(false)
        assertThat(payload.verbose).isEqualTo(false)
    }

    @Test
    fun `parses full payload`() {
        val root = rootWithTask("t1")
        val raw = json.parseToJsonElement(
            """{"root":"$root","task":"t1","agent":"metacode","model":"meta/avocado_dvsc_tester",
               "k":5,"force_rebuild":true,"verbose":true,
               "metacode_version":"LATEST","environment_type":"daytona",
               "agent_kwargs":{"max_tokens":"8192"},
               "env":{"FOO":"bar"},
               "env_passthrough":["OPENAI_API_KEY","LLAMA_API_KEY"],
               "mounts":["/host:/container:ro"]}""",
        ).jsonObject

        val payload = (parser.parse(raw) as ParseResult.Valid).payload

        assertThat(payload.agent).isEqualTo("metacode")
        assertThat(payload.model).isEqualTo("meta/avocado_dvsc_tester")
        assertThat(payload.k).isEqualTo(5)
        assertThat(payload.forceRebuild).isEqualTo(true)
        assertThat(payload.verbose).isEqualTo(true)
        assertThat(payload.metacodeVersion).isEqualTo("LATEST")
        assertThat(payload.environmentType).isEqualTo("daytona")
        assertThat(payload.agentKwargs).isEqualTo(mapOf("max_tokens" to "8192"))
        assertThat(payload.env).isEqualTo(mapOf("FOO" to "bar"))
        assertThat(payload.envPassthrough).isEqualTo(listOf("OPENAI_API_KEY", "LLAMA_API_KEY"))
        assertThat(payload.mounts).isEqualTo(listOf("/host:/container:ro"))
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
        val root = rootWithTask("kept")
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
        val raw = json.parseToJsonElement("""{"root":"$root","task":"t","agent":"terminus-2"}""").jsonObject
        assertInvalid(parser.parse(raw), "agent must be one of")
    }

    @Test
    fun `rejects k out of range`() {
        val root = rootWithTask("t")
        val raw = json.parseToJsonElement("""{"root":"$root","task":"t","k":0}""").jsonObject
        assertInvalid(parser.parse(raw), "k must be 1..")
    }

    @Test
    fun `rejects unknown environment_type`() {
        val root = rootWithTask("t")
        val raw = json.parseToJsonElement(
            """{"root":"$root","task":"t","environment_type":"kubernetes"}""",
        ).jsonObject
        assertInvalid(parser.parse(raw), "environment_type must be one of")
    }

    private fun rootWithTask(taskName: String): File {
        val root = File(tmp.toFile(), "swebench").apply { mkdirs() }.canonicalFile
        File(root, taskName).mkdirs()
        return root
    }

    private fun assertInvalid(result: ParseResult<CodimangoInvocation>, fragment: String) {
        assertThat(result).isInstanceOf(ParseResult.Invalid::class)
        val message = (result as ParseResult.Invalid).message
        assertThat(message).contains(fragment)
    }
}
