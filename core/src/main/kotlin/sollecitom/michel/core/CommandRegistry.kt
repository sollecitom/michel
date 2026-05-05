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

        /**
         * Register every handler exposed by [module] in one shot. Modules are how a single
         * Gradle module can contribute a namespace of related commands (e.g. `codimango_cloud`
         * with sub-types `codimango_cloud/push`, `codimango_cloud/watch`, etc.) without each
         * one needing its own line in `Main.kt`.
         */
        fun register(module: CommandModule): Builder = apply {
            module.handlers.forEach(::register)
        }

        fun build(): CommandRegistry = CommandRegistry(handlers.toMap())
    }
}

/**
 * A grouping of related [CommandHandler]s exposed by a single Gradle module. Lets a module
 * contribute a namespace of commands (`<namespace>/<operation>`) without polluting `Main.kt`
 * with one registration line per operation.
 *
 * Type strings are still free-form on the wire — the `<namespace>/<operation>` convention is
 * just a documentation aid for users reading the allowlist. The registry doesn't parse it.
 */
interface CommandModule {

    /** The shared prefix of every handler's type — purely for documentation/discovery. */
    val namespace: String

    /** All command handlers this module contributes. */
    val handlers: List<CommandHandler>
}
