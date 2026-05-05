package sollecitom.michel.core

/**
 * Outcome of parsing a [Command]'s raw payload into a typed handler-specific value.
 *
 * Used together with [TypedCommandHandler] to cleanly separate validation from execution.
 *
 * @param P the typed payload; specific to each handler.
 */
sealed interface ParseResult<out P> {

    data class Valid<P>(val payload: P) : ParseResult<P>

    /**
     * Validation failed. [message] is reported back to the agent in the handler's error event.
     * Make it specific enough that the agent can correct the next command.
     */
    data class Invalid(val message: String) : ParseResult<Nothing>
}

/** Inline helper for the common map-on-valid pattern. */
inline fun <P, R> ParseResult<P>.flatMap(block: (P) -> ParseResult<R>): ParseResult<R> = when (this) {
    is ParseResult.Valid -> block(payload)
    is ParseResult.Invalid -> this
}
