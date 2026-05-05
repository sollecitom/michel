package sollecitom.michel.core

import java.io.File

/** A line from the input log, paired with its 0-based line number. */
data class InputLine(val lineNumber: Int, val raw: String)

/**
 * Reads new lines from the input log since the last read-cursor position. Stateless beyond
 * the cursor — call [pollNew] repeatedly; each call returns only lines added since the last
 * call.
 *
 * The input file is expected to be append-only JSONL. If the file shrinks (e.g., truncated by
 * a manual reset) but the cursor isn't reset, [pollNew] will return an empty list (cursor >
 * file size) — no spurious replay.
 */
class InputReader(
    private val file: File,
    private val nextReadPosition: () -> Int,
) {

    /** Returns lines from the read-cursor position up to current end-of-file. Empty when no new lines. */
    fun pollNew(): List<InputLine> {
        if (!file.exists()) return emptyList()
        val lines = file.readLines()
        val start = nextReadPosition()
        if (start >= lines.size) return emptyList()
        return lines.subList(start, lines.size).mapIndexed { offset, raw ->
            InputLine(lineNumber = start + offset, raw = raw)
        }
    }

    /** Read a single line at [lineNumber] (0-based). Returns null if out of range. */
    fun readLineAt(lineNumber: Int): String? {
        if (!file.exists()) return null
        val lines = file.readLines()
        return lines.getOrNull(lineNumber)
    }
}
