package sollecitom.michel.commands.codimango

/**
 * Serialises the section [snapshot → spawn → first-dir-detection] across all codimango handlers.
 *
 * codimango names its run dir `jobs/<timestamp>/` at second precision, where the timestamp is
 * computed inside the `codimango bench run` process — typically ~5 seconds after `ProcessBuilder.start()`
 * (subprocess + Daytona/Docker prep). Holding the lock only across `start()` is not enough: two
 * subprocesses spawned 1+ second apart can still produce dirs in the same second once their internal
 * timestamps are computed. Holding the lock until the new dir is observed on disk guarantees that
 * the next handler's snapshot includes it, and codimango's startup latency pushes the next dir into
 * a later second.
 *
 * The lock is held for ~5-15 seconds per spawn (codimango startup time). Pool concurrency is preserved
 * for the long polling/trial part — only the brief startup section is serialised.
 */
class SpawnGate {

    private val lock = Any()

    fun <T> withLock(block: () -> T): T = synchronized(lock) { block() }

    companion object {
        val GLOBAL: SpawnGate = SpawnGate()
    }
}
