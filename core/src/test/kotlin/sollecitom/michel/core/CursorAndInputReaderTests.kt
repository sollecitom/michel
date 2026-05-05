package sollecitom.michel.core

import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.test.Test

class CursorAndInputReaderTests {

    @TempDir lateinit var tmp: Path

    @Test
    fun `cursor returns 0 when file does not exist`() {
        val cursor = Cursor(File(tmp.toFile(), "absent"))
        assertThat(cursor.read()).isEqualTo(0)
    }

    @Test
    fun `cursor returns 0 when file content is unparseable`() {
        val cursor = Cursor(File(tmp.toFile(), "junk").apply { writeText("not-an-int") })
        assertThat(cursor.read()).isEqualTo(0)
    }

    @Test
    fun `cursor round-trips`() {
        val cursor = Cursor(File(tmp.toFile(), "c"))
        cursor.write(42)
        assertThat(cursor.read()).isEqualTo(42)
    }

    @Test
    fun `input reader returns empty when input file is missing`() {
        val cursor = Cursor(File(tmp.toFile(), "c"))
        val reader = InputReader(File(tmp.toFile(), "absent.jsonl"), cursor)
        assertThat(reader.pollNew()).isEmpty()
    }

    @Test
    fun `input reader returns lines from cursor onwards`() {
        val input = File(tmp.toFile(), "in.jsonl").apply {
            writeText("a\nb\nc\n")
        }
        val cursor = Cursor(File(tmp.toFile(), "c"))

        // first poll: cursor at 0 returns all 3 lines
        val first = InputReader(input, cursor).pollNew()
        assertThat(first.map { it.lineNumber }).isEqualTo(listOf(0, 1, 2))
        assertThat(first.map { it.raw }).isEqualTo(listOf("a", "b", "c"))

        // simulate cursor advance to past line 1
        cursor.write(2)
        val second = InputReader(input, cursor).pollNew()
        assertThat(second.map { it.lineNumber }).isEqualTo(listOf(2))
        assertThat(second.map { it.raw }).isEqualTo(listOf("c"))
    }

    @Test
    fun `input reader returns empty when cursor is past end of file`() {
        val input = File(tmp.toFile(), "in.jsonl").apply { writeText("a\n") }
        val cursor = Cursor(File(tmp.toFile(), "c")).apply { write(99) }
        assertThat(InputReader(input, cursor).pollNew()).isEmpty()
    }
}
