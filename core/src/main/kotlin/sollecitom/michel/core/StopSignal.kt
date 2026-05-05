package sollecitom.michel.core

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Cooperative stop signal shared between the Michel loop and any handler that wants to
 * trigger shutdown (currently just `shutdown/now`).
 *
 * Async handlers can't return [HandlerResult.Stop] meaningfully — they don't run on the
 * main loop thread. Instead they call [request] and the main loop polls [isRequested] to
 * decide when to exit its read-and-dispatch loop.
 */
class StopSignal {
    private val flag = AtomicBoolean(false)
    fun request() { flag.set(true) }
    fun isRequested(): Boolean = flag.get()
}
