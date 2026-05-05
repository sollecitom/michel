package sollecitom.michel.core

/**
 * The allow-list of command types Michel will execute. Built once at startup; immutable
 * thereafter. A command whose `type` isn't in the registry is rejected with a `michel.error`
 * event — this is the security boundary against arbitrary code execution from the input log.
 *
 * Use [Builder] to assemble at startup:
 *
 *     val registry = CommandRegistry.Builder()
 *         .register(NoopCommandHandler())
 *         .register(GradleCommandHandler(rootDir))
 *         .build()
 */
class CommandRegistry private constructor(
    private val handlers: Map<String, CommandHandler>,
) {

    /** All command types this registry will accept. */
    val allowedTypes: Set<String> get() = handlers.keys

    /** @return the handler for [type], or null if unregistered. */
    fun handlerFor(type: String): CommandHandler? = handlers[type]

    class Builder {

        private val handlers = mutableMapOf<String, CommandHandler>()

        fun register(handler: CommandHandler): Builder = apply {
            require(handler.type !in handlers) {
                "duplicate handler for type '${handler.type}': ${handlers[handler.type]} vs $handler"
            }
            require(handler.type.isNotBlank()) { "handler.type must be non-blank" }
            handlers[handler.type] = handler
        }

        fun build(): CommandRegistry = CommandRegistry(handlers.toMap())
    }
}
