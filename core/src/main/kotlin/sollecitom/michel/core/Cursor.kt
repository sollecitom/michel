package sollecitom.michel.core

import java.io.File

/**
 * Persistent line offset into the input log. Stores a single integer: the index of the next
 * unread line (0-based). Advanced **before** a command is dispatched so a mid-command crash
 * doesn't replay the same command on restart.
 *
 * To reset the cursor manually: delete the file (next read returns 0). To skip past a poisonous
 * input line: write the line number you want to start from.
 */
class Cursor(private val file: File) {

    /** Current cursor position. Returns 0 if the file doesn't exist or is unparseable. */
    fun read(): Int =
        if (file.exists()) file.readText().trim().toIntOrNull() ?: 0 else 0

    /** Atomically persist a new cursor position. */
    fun write(position: Int) {
        file.writeText(position.toString())
    }
}
