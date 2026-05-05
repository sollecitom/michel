package sollecitom.michel.app

import java.io.File

/**
 * Resolved Michel configuration. Built once at startup; immutable.
 *
 * Michel has exactly one configurable input: the **working directory**. State files live in a
 * `.michel_state/` subfolder under it, with fixed names (`input`, `output`, `cursor`). Handlers
 * receive their own context per-command — this config knows nothing about harbor, gradle, etc.
 *
 * @property workDir the chosen working directory
 * @property stateDir `<workDir>/.michel_state/` — created on startup if absent
 * @property inputFile `<stateDir>/input` — append-only command log (JSONL)
 * @property outputFile `<stateDir>/output` — append-only event log (JSONL)
 * @property cursorFile `<stateDir>/cursor` — line offset (single integer)
 */
data class MichelConfig(
    val workDir: File,
    val stateDir: File,
    val inputFile: File,
    val outputFile: File,
    val cursorFile: File,
) {
    companion object {

        const val STATE_DIR_NAME = ".michel_state"
        const val INPUT_FILE_NAME = "input"
        const val OUTPUT_FILE_NAME = "output"
        const val CURSOR_FILE_NAME = "cursor"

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
                cursorFile = File(stateDir, CURSOR_FILE_NAME),
            )
        }

        private fun sysProp(name: String): String? =
            System.getProperty(name)?.takeIf { it.isNotBlank() }
    }
}
