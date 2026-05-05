package sollecitom.michel.core

/**
 * Pluggable executor for one command type.
 *
 * Implementations must:
 *  1. Declare the [type] string they handle (matched against `Command.type`).
 *  2. Implement [handle] to do the work, emitting progress events via [EventEmitter].
 *  3. Return [HandlerResult.Continue] in the normal case, or [HandlerResult.Stop] to halt
 *     the main loop (used by `shutdown` and similar).
 *
 * Handlers should be stateless or hold only thread-safe state — they may be invoked from the
 * main loop thread sequentially today, but the interface is intentionally non-suspending so
 * future parallel dispatchers can call multiple handlers concurrently.
 */
interface CommandHandler {

    /** The command type this handler is registered for. Must be unique per [CommandRegistry]. */
    val type: String

    /**
     * Execute the command. Implementations validate their own typed payload from [Command.raw]
     * and emit `<type>.<state>` events for observability.
     *
     * Validation failures should emit a `<type>.error` event and return [HandlerResult.Continue]
     * (don't throw — runtime exceptions from handlers are caught by the main loop and surfaced
     * as `michel.error` events, which is less informative than a typed error).
     */
    fun handle(command: Command, emitter: EventEmitter): HandlerResult
}

/**
 * Outcome of a command. Most handlers return [Continue]; only special control commands
 * (shutdown, restart-trigger, etc.) return [Stop].
 */
sealed interface HandlerResult {
    object Continue : HandlerResult
    object Stop : HandlerResult
}
