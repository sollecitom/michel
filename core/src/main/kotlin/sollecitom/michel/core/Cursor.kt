package sollecitom.michel.core

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Persistent line offset into the input log. Stores a single integer: the index of the next
 * unread line (0-based).
 *
 * Writes are **atomic** on POSIX filesystems: content lands in a sibling tmp file, then
 * `Files.move(..., ATOMIC_MOVE)` swaps it into place. A SIGKILL or power loss during a
 * write leaves either the old or new content fully intact — never a half-written file.
 * The tmp file is left behind only if the process dies between write and rename, which is
 * harmless (next call overwrites it).
 *
 * To reset manually: delete the file. To skip past a poisonous input line: write the line
 * number you want to start from.
 */
class Cursor(private val file: File) {

    /** Current cursor position. Returns 0 if the file doesn't exist or is unparseable. */
    fun read(): Int =
        if (file.exists()) file.readText().trim().toIntOrNull() ?: 0 else 0

    /** Atomically persist a new cursor position. Crash-safe across the write. */
    fun write(position: Int) {
        atomicWriteText(file, position.toString())
    }

    companion object {
        /**
         * Write [content] to [target] atomically: write to a sibling tmp file, then
         * `ATOMIC_MOVE` over the target. Crash-safe on POSIX (Linux, macOS).
         *
         * Exposed at the companion level so [ProgressTracker] (and any future cursor-like
         * state) can use the same primitive without duplicating the logic.
         */
        fun atomicWriteText(target: File, content: String) {
            val parent = target.parentFile ?: File(".")
            val tmp = File.createTempFile(target.name + ".", ".tmp", parent)
            try {
                tmp.writeText(content)
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (e: Exception) {
                tmp.delete()
                throw e
            }
        }
    }
}
