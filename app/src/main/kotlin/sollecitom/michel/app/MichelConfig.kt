package sollecitom.michel.app

import java.io.File

/**
 * Resolved Michel configuration. Built once at startup; immutable.
 *
 * Michel has exactly one configurable input: the **working directory**. State files live in
 * a `.michel_state/` subfolder under it. Handlers receive their own context per-command —
 * this config knows nothing about harbor, gradle, etc.
 *
 * Cursor state changed in 2026-05-05 from a single `cursor` file to two pieces:
 *  - `read_cursor` — global next-line-to-read (single int)
 *  - `process_cursors` — JSON `{namespace: int, ...}` of per-namespace next-unfinished line
 *
 * The legacy `cursor` file is referenced for one-time migration on first start (seeds the
 * read cursor only; per-namespace cursors default to 0 and the first restart will replay
 * everything below the legacy cursor as a one-time correction).
 *
 * @property workDir the chosen working directory
 * @property stateDir `<workDir>/.michel_state/` — created on startup if absent
 * @property inputFile `<stateDir>/input` — append-only command log (JSONL)
 * @property outputFile `<stateDir>/output` — append-only event log (JSONL)
 * @property readCursorFile `<stateDir>/read_cursor` — next line index to read (int)
 * @property processCursorsFile `<stateDir>/process_cursors` — per-namespace cursors (JSON)
 * @property legacyCursorFile `<stateDir>/cursor` — old single cursor; seeds new files on
 *   first start if present, then ignored
 */
data class MichelConfig(
    val workDir: File,
    val stateDir: File,
    val inputFile: File,
    val outputFile: File,
    val readCursorFile: File,
    val processCursorsFile: File,
    val legacyCursorFile: File,
) {
    companion object {

        const val STATE_DIR_NAME = ".michel_state"
        const val INPUT_FILE_NAME = "input"
        const val OUTPUT_FILE_NAME = "output"
        const val READ_CURSOR_FILE_NAME = "read_cursor"
        const val PROCESS_CURSORS_FILE_NAME = "process_cursors"
        const val LEGACY_CURSOR_FILE_NAME = "cursor"

        /**
         * Build the config from a single working directory. Resolution: the system property
         * `michel.workdir` (highest priority — set by the wrapper script), else the directory
         * Michel was launched from.
         */
        fun fromSystemProperties(): MichelConfig {
            val workDir = sysProp("michel.workdir")?.let(::File)?.canonicalFile
                ?: File(System.getProperty("user.dir")).canonicalFile
            return forWorkDir(workDir)
        }

        /** Construct a config for an explicit working directory. Pure; no I/O. */
        fun forWorkDir(workDir: File): MichelConfig {
            val stateDir = File(workDir, STATE_DIR_NAME)
            return MichelConfig(
                workDir = workDir,
                stateDir = stateDir,
                inputFile = File(stateDir, INPUT_FILE_NAME),
                outputFile = File(stateDir, OUTPUT_FILE_NAME),
                readCursorFile = File(stateDir, READ_CURSOR_FILE_NAME),
                processCursorsFile = File(stateDir, PROCESS_CURSORS_FILE_NAME),
                legacyCursorFile = File(stateDir, LEGACY_CURSOR_FILE_NAME),
            )
        }

        private fun sysProp(name: String): String? =
            System.getProperty(name)?.takeIf { it.isNotBlank() }
    }
}
