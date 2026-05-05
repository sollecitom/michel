package sollecitom.michel.commands.harbor

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.containsSubList
import assertk.assertions.doesNotContain
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.test.Test

class HarborArgvBuilderTests {

    @TempDir lateinit var tmp: Path

    @Test
    fun `minimal invocation produces base argv`() {
        val builder = HarborArgvBuilder(File(tmp.toFile(), "fb.json"))
        val argv = builder.build(invocation())

        assertThat(argv).containsSubList(
            listOf("harbor", "run", "-p", "task-x", "-a", "oracle", "-k", "1", "-n", "1"),
        )
        assertThat(argv).doesNotContain("-m")
        assertThat(argv).doesNotContain("--config")
    }

    @Test
    fun `model is appended when present`() {
        val argv = HarborArgvBuilder(File(tmp.toFile(), "fb.json")).build(
            invocation(model = "openai/sonnet"),
        )
        assertThat(argv).containsSubList(listOf("-m", "openai/sonnet"))
    }

    @Test
    fun `force_build writes config file and adds --config`() {
        val configPath = File(tmp.toFile(), "fb.json")
        val argv = HarborArgvBuilder(configPath).build(invocation(forceBuild = true))

        assertThat(argv).containsSubList(listOf("--config", configPath.absolutePath))
        assertThat(configPath.readText()).contains("force_build")
    }

    @Test
    fun `agent kwargs add --ak per entry`() {
        val argv = HarborArgvBuilder(File(tmp.toFile(), "fb.json")).build(
            invocation(agentKwargs = mapOf("max_tokens" to "8192", "temp" to "0.7")),
        )
        assertThat(argv).contains("--ak")
        assertThat(argv).contains("max_tokens=8192")
        assertThat(argv).contains("temp=0.7")
    }

    private fun invocation(
        model: String? = null,
        forceBuild: Boolean = false,
        agentKwargs: Map<String, String> = emptyMap(),
    ) = HarborInvocation(
        root = tmp.toFile(),
        task = "task-x",
        agent = "oracle",
        model = model,
        k = 1,
        n = 1,
        forceBuild = forceBuild,
        agentKwargs = agentKwargs,
    )
}
