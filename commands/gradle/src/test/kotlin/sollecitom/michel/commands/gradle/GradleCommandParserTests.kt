package sollecitom.michel.commands.gradle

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

class GradleCommandParserTests {

    @TempDir lateinit var tmp: Path

    private val json = Json
    private val parser = GradleCommandParser()

    @Test
    fun `parses minimal valid payload`() {
        val cwd = workingDirWithGradlew()
        val raw = json.parseToJsonElement(
            """{"cwd":"$cwd","args":["--version"]}""",
        ).jsonObject

        val payload = (parser.parse(raw) as ParseResult.Valid).payload

        assertThat(payload.workingDir.canonicalFile).isEqualTo(cwd.canonicalFile)
        assertThat(payload.args).isEqualTo(listOf("--version"))
        assertThat(payload.timeoutSec).isEqualTo(GradleEvents.DEFAULT_TIMEOUT_SEC)
    }

    @Test
    fun `applies subfolder onto cwd`() {
        val cwd = workingDirWithGradlew()
        val sub = File(cwd, "sub").apply { mkdirs() }
        // gradlew inside the subfolder so canExecute passes
        File(sub, "gradlew").apply { writeText("#!/bin/sh\n"); setExecutable(true) }
        val raw = json.parseToJsonElement(
            """{"cwd":"$cwd","subfolder":"sub","args":["build"]}""",
        ).jsonObject

        val payload = (parser.parse(raw) as ParseResult.Valid).payload

        assertThat(payload.workingDir).isEqualTo(sub.canonicalFile)
    }

    @Test
    fun `caps timeout to the allowed range`() {
        val cwd = workingDirWithGradlew()
        val raw = json.parseToJsonElement(
            """{"cwd":"$cwd","args":["build"],"timeout_sec":99999}""",
        ).jsonObject

        val payload = (parser.parse(raw) as ParseResult.Valid).payload

        assertThat(payload.timeoutSec).isEqualTo(GradleEvents.MAX_TIMEOUT_SEC)
    }

    @Test
    fun `rejects missing cwd`() {
        val raw = json.parseToJsonElement("""{"args":["build"]}""").jsonObject
        assertInvalid(parser.parse(raw), "missing 'cwd'")
    }

    @Test
    fun `rejects cwd that is not a directory`() {
        val raw = json.parseToJsonElement("""{"cwd":"/does/not/exist","args":["build"]}""").jsonObject
        assertInvalid(parser.parse(raw), "not a directory")
    }

    @Test
    fun `rejects missing args`() {
        val cwd = workingDirWithGradlew()
        val raw = json.parseToJsonElement("""{"cwd":"$cwd"}""").jsonObject
        assertInvalid(parser.parse(raw), "args")
    }

    @Test
    fun `rejects empty args array`() {
        val cwd = workingDirWithGradlew()
        val raw = json.parseToJsonElement("""{"cwd":"$cwd","args":[]}""").jsonObject
        assertInvalid(parser.parse(raw), "args")
    }

    @Test
    fun `rejects gradlew that is not executable`() {
        val cwd = File(tmp.toFile(), "no-wrapper").apply { mkdirs() }.canonicalFile
        val raw = json.parseToJsonElement("""{"cwd":"$cwd","args":["build"]}""").jsonObject
        assertInvalid(parser.parse(raw), "gradlew not executable")
    }

    private fun workingDirWithGradlew(): File {
        val cwd = File(tmp.toFile(), "proj").apply { mkdirs() }.canonicalFile
        File(cwd, "gradlew").apply {
            writeText("#!/bin/sh\necho gradle 9.0\n")
            setExecutable(true)
        }
        return cwd
    }

    private fun assertInvalid(result: ParseResult<GradleInvocation>, fragment: String) {
        assertThat(result).isInstanceOf(ParseResult.Invalid::class)
        val message = (result as ParseResult.Invalid).message
        assertThat(message).contains(fragment)
    }
}
