package sollecitom.michel.core

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.io.TempDir
import sollecitom.michel.core.process.PathResolver
import java.io.File
import java.nio.file.Path
import kotlin.test.Test

class PathResolverTests {

    @TempDir lateinit var tmp: Path

    private val base get() = tmp.toFile().canonicalFile

    @Test
    fun `relative path resolves against the given base`() {
        val sub = File(base, "src").apply { mkdirs() }
        assertThat(PathResolver.resolve("src", null, base)).isEqualTo(sub.canonicalFile)
    }

    @Test
    fun `absolute path is used as-is`() {
        val abs = File(base, "abs").apply { mkdirs() }
        assertThat(PathResolver.resolve(abs.absolutePath, null, base)).isEqualTo(abs.canonicalFile)
    }

    @Test
    fun `subfolder appended onto path`() {
        val sub = File(base, "src/kotlin").apply { mkdirs() }
        assertThat(PathResolver.resolve("src", "kotlin", base)).isEqualTo(sub.canonicalFile)
    }

    @Test
    fun `absolute subfolder wins over base+path`() {
        val abs = File(base, "abs").apply { mkdirs() }
        assertThat(PathResolver.resolve("src", abs.absolutePath, base)).isEqualTo(abs.canonicalFile)
    }

    @Test
    fun `null path resolves to base`() {
        assertThat(PathResolver.resolve(null, null, base)).isEqualTo(base)
    }

    @Test
    fun `blank path resolves to base`() {
        assertThat(PathResolver.resolve("   ", null, base)).isEqualTo(base)
    }
}
