package sollecitom.michel.core

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks every command currently being executed by an [ExecutorRegistry]-backed handler.
 *
 * Used by:
 *  - the Michel loop to register new dispatches and de-register on completion
 *  - `control/cancel` to look up the [CompletableFuture] for a target command id and call
 *    `.cancel(true)` (which sends an interrupt to the handler's virtual thread)
 *  - `control/list_inflight` to snapshot what's currently running
 *
 * Thread-safe; backed by [ConcurrentHashMap].
 */
class InFlightRegistry {

    /** Per-entry record. Includes the command type so `list_inflight` can group by it. */
    data class Entry(val type: String, val future: CompletableFuture<Void>)

    private val entries = ConcurrentHashMap<String, Entry>()

    fun register(commandId: String, type: String, future: CompletableFuture<Void>) {
        entries[commandId] = Entry(type, future)
    }

    fun unregister(commandId: String) {
        entries.remove(commandId)
    }

    fun get(commandId: String): Entry? = entries[commandId]

    /** Snapshot for diagnostics / `control/list_inflight`. */
    fun snapshot(): Map<String, Entry> = entries.toMap()
}
