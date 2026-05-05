package sollecitom.michel.core.process

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit

/**
 * Maps a command-type **namespace** to its executor. Every type that doesn't have a specific
 * mapping falls back to [defaultExecutor] (unbounded virtual-thread per task — appropriate
 * for cheap fire-and-forget work like `noop/ack`).
 *
 * Sized pools exist for namespaces whose handlers spawn external processes (Docker, Gradle):
 * running too many in parallel thrashes the underlying tool. The numbers are starting points
 * — bump them if your machine can take it.
 *
 * All executors use **virtual threads** (Loom) — perfect for the I/O-bound `proc.waitFor` /
 * `Thread.sleep` poll loops the long-running handlers do. Cheap to interrupt, cheap to
 * create.
 */
class ExecutorRegistry(
    /** Per-namespace executors. Use the namespace string only — `harbor`, not `harbor/run`. */
    private val byNamespace: Map<String, ExecutorService>,
    private val defaultExecutor: ExecutorService,
) {

    /** Look up the executor for a command type like `codimango_cloud/run` or `harbor/run`. */
    fun forType(type: String): ExecutorService {
        val namespace = type.substringBefore('/', missingDelimiterValue = type)
        return byNamespace[namespace] ?: defaultExecutor
    }

    /** Shut down all executors gracefully (no new tasks accepted, in-flight tasks finish). */
    fun shutdown() {
        byNamespace.values.forEach { it.shutdown() }
        defaultExecutor.shutdown()
    }

    /** Cancel all in-flight tasks (interrupts running threads). */
    fun shutdownNow() {
        byNamespace.values.forEach { it.shutdownNow() }
        defaultExecutor.shutdownNow()
    }

    /**
     * Wait for all executors to terminate, sharing the given budget across them. Returns
     * `true` only if every executor terminated within the budget.
     *
     * Used by the **drain** path: `shutdown()` (no `Now`) lets in-flight tasks complete; this
     * blocks until they do (or the budget expires). Each executor gets the *remaining* time,
     * not the full budget — so 1h total budget shared across 8 pools is still 1h, not 8h.
     */
    fun awaitTermination(timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        for (exec in byNamespace.values + defaultExecutor) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) return false
            if (!exec.awaitTermination(remaining, TimeUnit.MILLISECONDS)) return false
        }
        return true
    }

    companion object {
        /** Build the default registry with sensible per-namespace pool sizes. */
        fun standard(): ExecutorRegistry {
            val factory: ThreadFactory = Thread.ofVirtual().factory()
            return ExecutorRegistry(
                byNamespace = mapOf(
                    // Long-running, Docker-heavy: 2 in parallel is OK on a modern laptop.
                    "codimango" to Executors.newFixedThreadPool(2, factory),
                    "harbor" to Executors.newFixedThreadPool(2, factory),
                    // Cloud orchestrator: also runs subprocess (git, codimango api), but those
                    // are cheap; the long part is the watch poll. 2 in parallel.
                    "codimango_cloud" to Executors.newFixedThreadPool(2, factory),
                    // Gradle daemon contention: keep at 1.
                    "gradle" to Executors.newSingleThreadExecutor(factory),
                    // `just` is cheap.
                    "just" to Executors.newFixedThreadPool(2, factory),
                    // Control commands must always be responsive, never queued behind heavy work.
                    "control" to Executors.newFixedThreadPool(1, factory),
                    // Shutdown likewise — its own dedicated single-thread executor.
                    "shutdown" to Executors.newSingleThreadExecutor(factory),
                    // Noop is trivially fast.
                    "noop" to Executors.newFixedThreadPool(1, factory),
                ),
                defaultExecutor = Executors.newThreadPerTaskExecutor(factory),
            )
        }
    }
}
