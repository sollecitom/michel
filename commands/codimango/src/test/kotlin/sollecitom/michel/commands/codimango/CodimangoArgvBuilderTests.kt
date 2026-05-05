package sollecitom.michel.commands.codimango

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsSubList
import assertk.assertions.doesNotContain
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.test.Test

class CodimangoArgvBuilderTests {

    @TempDir lateinit var tmp: Path

    @Test
    fun `minimal invocation produces base argv`() {
        val argv = CodimangoArgvBuilder().build(invocation())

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
        val argv = CodimangoArgvBuilder().build(invocation(model = "meta/avocado_dvsc_tester"))
        assertThat(argv).containsSubList(listOf("-m", "meta/avocado_dvsc_tester"))
    }

    @Test
    fun `force_rebuild adds -f flag`() {
        val argv = CodimangoArgvBuilder().build(invocation(forceRebuild = true))
        assertThat(argv).contains("-f")
    }

    @Test
    fun `verbose adds -v flag`() {
        val argv = CodimangoArgvBuilder().build(invocation(verbose = true))
        assertThat(argv).contains("-v")
    }

    @Test
    fun `metacode_version adds --metacode-version`() {
        val argv = CodimangoArgvBuilder().build(invocation(metacodeVersion = "0.42"))
        assertThat(argv).containsSubList(listOf("--metacode-version", "0.42"))
    }

    @Test
    fun `environment_type daytona is forwarded`() {
        val argv = CodimangoArgvBuilder().build(invocation(environmentType = "daytona"))
        assertThat(argv).containsSubList(listOf("--environment-type", "daytona"))
    }

    @Test
    fun `agent kwargs add --agent-kwarg per entry`() {
        val argv = CodimangoArgvBuilder().build(
            invocation(agentKwargs = mapOf("max_tokens" to "8192", "temp" to "0.7")),
        )
        assertThat(argv).contains("--agent-kwarg")
        assertThat(argv).contains("max_tokens=8192")
        assertThat(argv).contains("temp=0.7")
    }

    @Test
    fun `env entries add -e per entry`() {
        val argv = CodimangoArgvBuilder().build(
            invocation(env = mapOf("FOO" to "bar")),
        )
        assertThat(argv).contains("-e")
        assertThat(argv).contains("FOO=bar")
    }

    @Test
    fun `mounts add --mount per entry`() {
        val argv = CodimangoArgvBuilder().build(
            invocation(mounts = listOf("/host:/container:ro", "/host2:/container2")),
        )
        assertThat(argv).contains("--mount")
        assertThat(argv).contains("/host:/container:ro")
        assertThat(argv).contains("/host2:/container2")
    }

    private fun invocation(
        model: String? = null,
        forceRebuild: Boolean = false,
        verbose: Boolean = false,
        metacodeVersion: String? = null,
        environmentType: String = "docker",
        agentKwargs: Map<String, String> = emptyMap(),
        env: Map<String, String> = emptyMap(),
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
        mounts = mounts,
    )
}
