package sollecitom.michel.commands.codimango

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsSubList
import assertk.assertions.doesNotContain
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test

class CodimangoArgvBuilderTests {

    @TempDir lateinit var tmp: Path

    private fun argvOf(invocation: CodimangoInvocation, redacted: Boolean = false,
                       envResolver: (String) -> String? = { null }): List<String> =
        CodimangoArgvBuilder(envResolver).build(invocation, redacted).argv

    @Test
    fun `minimal invocation produces base argv`() {
        val argv = argvOf(invocation())

        assertThat(argv).containsSubList(
            listOf(
                "codimango", "bench", "run",
                "-p", "task-x",
                "-a", "oracle",
                "-k", "1",
                "--environment-type", "docker",
            ),
        )
        assertThat(argv).doesNotContain("-m")
        assertThat(argv).doesNotContain("-f")
        assertThat(argv).doesNotContain("-v")
        assertThat(argv).doesNotContain("--metacode-version")
        assertThat(argv).doesNotContain("-n")
    }

    @Test
    fun `model is appended when present`() {
        val argv = argvOf(invocation(model = "meta/avocado_dvsc_tester"))
        assertThat(argv).containsSubList(listOf("-m", "meta/avocado_dvsc_tester"))
    }

    @Test
    fun `force_rebuild adds -f flag`() {
        val argv = argvOf(invocation(forceRebuild = true))
        assertThat(argv).contains("-f")
    }

    @Test
    fun `verbose adds -v flag`() {
        val argv = argvOf(invocation(verbose = true))
        assertThat(argv).contains("-v")
    }

    @Test
    fun `metacode_version adds --metacode-version`() {
        val argv = argvOf(invocation(metacodeVersion = "0.42"))
        assertThat(argv).containsSubList(listOf("--metacode-version", "0.42"))
    }

    @Test
    fun `environment_type daytona is forwarded`() {
        val argv = argvOf(invocation(environmentType = "daytona"))
        assertThat(argv).containsSubList(listOf("--environment-type", "daytona"))
    }

    @Test
    fun `agent kwargs add --agent-kwarg per entry`() {
        val argv = argvOf(invocation(agentKwargs = mapOf("max_tokens" to "8192", "temp" to "0.7")))
        assertThat(argv).contains("--agent-kwarg")
        assertThat(argv).contains("max_tokens=8192")
        assertThat(argv).contains("temp=0.7")
    }

    @Test
    fun `env entries add -e per entry`() {
        val argv = argvOf(invocation(env = mapOf("FOO" to "bar")))
        assertThat(argv).contains("-e")
        assertThat(argv).contains("FOO=bar")
    }

    @Test
    fun `mounts add --mount per entry`() {
        val argv = argvOf(invocation(mounts = listOf("/host:/container:ro", "/host2:/container2")))
        assertThat(argv).contains("--mount")
        assertThat(argv).contains("/host:/container:ro")
        assertThat(argv).contains("/host2:/container2")
    }

    @Test
    fun `implicit passthrough auto-forwards Avocado auth set when host vars present`() {
        val resolver = { name: String -> when (name) {
            "OPENAI_API_KEY" -> "LLM|secret|abc"
            "OPENAI_API_BASE" -> "https://api.llama.com/compat/v1/"
            else -> null
        }}
        val argv = CodimangoArgvBuilder(resolver).build(invocation()).argv
        // Original-name forward (for non-metacode agents):
        assertThat(argv).contains("OPENAI_API_KEY=LLM|secret|abc")
        // Renamed forward (the metacode-container fix `-e LLAMA_API_KEY=\$OPENAI_API_KEY`):
        assertThat(argv).contains("LLAMA_API_KEY=LLM|secret|abc")
        // Base URL forward:
        assertThat(argv).contains("OPENAI_API_BASE=https://api.llama.com/compat/v1/")
    }

    @Test
    fun `implicit passthrough silently skips vars not in env`() {
        val argv = CodimangoArgvBuilder { null }.build(invocation()).argv
        assertThat(argv).doesNotContain("OPENAI_API_KEY=")
        assertThat(argv).doesNotContain("OPENAI_API_BASE=")
    }

    @Test
    fun `implicit passthrough redacts when redacted=true`() {
        val resolver = { _: String -> "secretvalue" }
        val argv = CodimangoArgvBuilder(resolver).build(invocation(), redacted = true).argv
        assertThat(argv).contains("OPENAI_API_KEY=<redacted>")
        assertThat(argv).contains("LLAMA_API_KEY=<redacted>")
        assertThat(argv).contains("OPENAI_API_BASE=<redacted>")
        assertThat(argv).doesNotContain("OPENAI_API_KEY=secretvalue")
        assertThat(argv).doesNotContain("LLAMA_API_KEY=secretvalue")
    }

    @Test
    fun `explicit env_passthrough does not duplicate implicit forwarding`() {
        val resolver = { _: String -> "v" }
        val argv = CodimangoArgvBuilder(resolver).build(
            invocation(envPassthrough = listOf("OPENAI_API_KEY")),
        ).argv
        // Should appear exactly once (explicit takes precedence; implicit is skipped for it)
        assertThat(argv.count { it == "OPENAI_API_KEY=v" }).isEqualTo(1)
    }

    @Test
    fun `env_passthrough resolves values from envResolver`() {
        val resolver = { name: String -> if (name == "OPENAI_API_KEY") "LLM|secret|abc" else null }
        val result = CodimangoArgvBuilder(resolver).build(
            invocation(envPassthrough = listOf("OPENAI_API_KEY")),
        )
        assertThat(result.argv).contains("OPENAI_API_KEY=LLM|secret|abc")
        assertThat(result.missingEnv).isEmpty()
    }

    @Test
    fun `env_passthrough redacts values when redacted=true`() {
        val resolver = { name: String -> if (name == "OPENAI_API_KEY") "LLM|secret|abc" else null }
        val result = CodimangoArgvBuilder(resolver).build(
            invocation(envPassthrough = listOf("OPENAI_API_KEY")),
            redacted = true,
        )
        assertThat(result.argv).contains("OPENAI_API_KEY=<redacted>")
        assertThat(result.argv).doesNotContain("OPENAI_API_KEY=LLM|secret|abc")
    }

    @Test
    fun `env_passthrough reports missing env vars without adding them to argv`() {
        val result = CodimangoArgvBuilder { null }.build(
            invocation(envPassthrough = listOf("MISSING_VAR")),
        )
        assertThat(result.argv).doesNotContain("-e")
        assertThat(result.missingEnv).isEqualTo(listOf("MISSING_VAR"))
    }

    private fun invocation(
        model: String? = null,
        forceRebuild: Boolean = false,
        verbose: Boolean = false,
        metacodeVersion: String? = null,
        environmentType: String = "docker",
        agentKwargs: Map<String, String> = emptyMap(),
        env: Map<String, String> = emptyMap(),
        envPassthrough: List<String> = emptyList(),
        mounts: List<String> = emptyList(),
    ) = CodimangoInvocation(
        root = tmp.toFile(),
        task = "task-x",
        agent = "oracle",
        model = model,
        k = 1,
        forceRebuild = forceRebuild,
        verbose = verbose,
        metacodeVersion = metacodeVersion,
        environmentType = environmentType,
        agentKwargs = agentKwargs,
        env = env,
        envPassthrough = envPassthrough,
        mounts = mounts,
    )
}
