package sollecitom.michel.commands.just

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

class JustCommandParserTests {

    @TempDir lateinit var tmp: Path

    private val json = Json

    /** Stub resolver: returns the binary regardless of path. Lets us test parser logic without
     *  depending on a `just` install on the test machine. */
    private fun parserWithStubBinary(binary: File) = JustCommandParser(executableResolver = { binary })

    @Test
    fun `parses minimal valid payload`() {
        val cwd = File(tmp.toFile(), "proj").apply { mkdirs() }.canonicalFile
        val justBin = File(tmp.toFile(), "just").apply {
            writeText("#!/bin/sh\n"); setExecutable(true)
        }
        val raw = json.parseToJsonElement("""{"cwd":"$cwd","args":["recipe"]}""").jsonObject

        val payload = (parserWithStubBinary(justBin).parse(raw) as ParseResult.Valid).payload

        assertThat(payload.workingDir).isEqualTo(cwd)
        assertThat(payload.args).isEqualTo(listOf("recipe"))
        assertThat(payload.justBinary).isEqualTo(justBin)
    }

    @Test
    fun `rejects missing cwd`() {
        val raw = json.parseToJsonElement("""{"args":["recipe"]}""").jsonObject
        assertInvalid(parserWithStubBinary(stubBinary()).parse(raw), "missing 'cwd'")
    }

    @Test
    fun `rejects cwd that is not a directory`() {
        val raw = json.parseToJsonElement("""{"cwd":"/does/not/exist","args":["x"]}""").jsonObject
        assertInvalid(parserWithStubBinary(stubBinary()).parse(raw), "not a directory")
    }

    @Test
    fun `rejects empty args`() {
        val cwd = File(tmp.toFile(), "proj").apply { mkdirs() }.canonicalFile
        val raw = json.parseToJsonElement("""{"cwd":"$cwd","args":[]}""").jsonObject
        assertInvalid(parserWithStubBinary(stubBinary()).parse(raw), "args")
    }

    @Test
    fun `rejects when just binary cannot be located`() {
        val cwd = File(tmp.toFile(), "proj").apply { mkdirs() }.canonicalFile
        val raw = json.parseToJsonElement("""{"cwd":"$cwd","args":["x"]}""").jsonObject
        val parser = JustCommandParser(executableResolver = { null })
        assertInvalid(parser.parse(raw), "just binary not found")
    }

    private fun stubBinary(): File = File(tmp.toFile(), "just").apply {
        writeText("#!/bin/sh\n"); setExecutable(true)
    }

    private fun assertInvalid(result: ParseResult<JustInvocation>, fragment: String) {
        assertThat(result).isInstanceOf(ParseResult.Invalid::class)
        val message = (result as ParseResult.Invalid).message
        assertThat(message).contains(fragment)
    }
}
