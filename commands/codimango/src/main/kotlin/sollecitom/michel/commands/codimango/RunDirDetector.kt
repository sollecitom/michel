package sollecitom.michel.commands.codimango

import java.io.File

/**
 * Polls a directory waiting for codimango to create its run-output directory. Codimango
 * doesn't tell us where it'll write — we have to infer by diffing the contents of
 * `<rootDir>/jobs/` before and after the codimango process starts.
 *
 * Returns the newly-created directory once it appears, or null if [timeoutMs] elapses first.
 *
 * Mirrors the same logic used for harbor — both CLIs write to `<root>/jobs/<timestamp>/`.
 */
class RunDirDetector(
    private val jobsDir: File,
    private val pollIntervalMs: Long = 5_000L,
) {

    /** Snapshot of current job directories — call before invoking codimango. */
    fun snapshot(): Set<String> = listSubdirs()

    /**
     * Wait until a new directory appears in [jobsDir] beyond what was in [previous].
     *
     * @param isProcessAlive periodic check — if the process dies before creating the dir,
     *  we abort waiting and return null so the caller can emit an early-exit error.
     * @return the newest new dir, or null on timeout / process death.
     */
    fun waitForNewDir(
        previous: Set<String>,
        timeoutMs: Long,
        isProcessAlive: () -> Boolean,
    ): File? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(pollIntervalMs)
            } catch (_: InterruptedException) {
                return null
            }
            if (!isProcessAlive()) return null
            val newDirs = listSubdirs() - previous
            val newest = newDirs.maxOrNull() ?: continue
            return File(jobsDir, newest)
        }
        return null
    }

    private fun listSubdirs(): Set<String> =
        jobsDir.listFiles { f -> f.isDirectory }?.map { it.name }?.toSet() ?: emptySet()
}
