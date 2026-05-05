package sollecitom.michel.core.process

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock

/**
 * Per-key reentrant locks. `withLock(key) { ... }` serializes blocks that target the same
 * `key`; different keys proceed in parallel.
 *
 * Used to dodge the codimango / harbor "same task in same wall-clock second" race
 * condition: two `codimango bench run` invocations against the same task pick the same
 * `jobs/<timestamp>/` directory and corrupt each other's run state. Wrapping the spawn
 * in `withLock(payload.task)` ensures only one same-task invocation runs at a time;
 * different tasks still run in parallel via the namespace executor pool.
 *
 * Lock acquisition is **interruptible** so it cooperates with `control/cancel` —
 * `lockInterruptibly` propagates the interrupt rather than swallowing it.
 *
 * Thread-safe; lazy-initialises the per-key lock via `ConcurrentHashMap.computeIfAbsent`.
 */
class PerKeyLock<K : Any> {

    private val locks = ConcurrentHashMap<K, ReentrantLock>()

    private fun lockFor(key: K): ReentrantLock = locks.computeIfAbsent(key) { ReentrantLock() }

    /**
     * Acquire the lock for [key], run [block], release. Interruptible: if the calling
     * thread is interrupted while waiting for the lock (e.g. via `control/cancel`),
     * throws `InterruptedException`.
     */
    fun <R> withLock(key: K, block: () -> R): R {
        val lock = lockFor(key)
        lock.lockInterruptibly()
        try {
            return block()
        } finally {
            lock.unlock()
        }
    }

    /** For diagnostics: how many distinct keys currently have locks. */
    fun trackedKeys(): Int = locks.size
}
