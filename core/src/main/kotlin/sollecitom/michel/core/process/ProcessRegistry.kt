package sollecitom.michel.core.process

import java.util.concurrent.TimeUnit

/**
 * Thread-safe set of currently-spawned child processes.
 *
 * Handlers that spawn long-running children (codimango, harbor, ProcessExecutor) register the
 * `Process` here for the duration of the call and unregister in a `finally` block. Michel's
 * shutdown path ([terminateAll]) iterates the registry and cleans up — sending SIGTERM, waiting
 * out a grace period, then SIGKILL'ing stragglers.
 *
 * Without this, CTRL+C or a `shutdown` command leaves long-running children (a 30-min codimango
 * sweep, a Gradle build) orphaned with no cleanup.
 */
class ProcessRegistry {

    private val lock = Any()
    private val processes = LinkedHashSet<Process>()

    /** Add [proc] to the registry. Idempotent. */
    fun register(proc: Process) {
        synchronized(lock) { processes.add(proc) }
    }

    /** Remove [proc] from the registry. Idempotent. */
    fun unregister(proc: Process) {
        synchronized(lock) { processes.remove(proc) }
    }

    /** Snapshot of current registered processes, for diagnostics/tests. */
    fun snapshot(): List<Process> = synchronized(lock) { processes.toList() }

    /**
     * Politely shut down every registered process.
     *
     * 1. Send SIGTERM ([Process.destroy]) to all alive children.
     * 2. Wait up to [gracePeriodMs] for them to exit.
     * 3. SIGKILL ([Process.destroyForcibly]) any straggler.
     *
     * Returns the number of processes that were alive when this was called.
     */
    fun terminateAll(gracePeriodMs: Long = DEFAULT_GRACE_PERIOD_MS): Int {
        val snapshot = synchronized(lock) { processes.toList() }
        val initiallyAlive = snapshot.filter { it.isAlive }
        initiallyAlive.forEach { runCatching { it.destroy() } }

        val deadline = System.currentTimeMillis() + gracePeriodMs
        for (p in initiallyAlive) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) break
            runCatching { p.waitFor(remaining, TimeUnit.MILLISECONDS) }
        }

        initiallyAlive.filter { it.isAlive }.forEach { runCatching { it.destroyForcibly() } }
        return initiallyAlive.size
    }

    companion object {
        const val DEFAULT_GRACE_PERIOD_MS: Long = 10_000L
    }
}
