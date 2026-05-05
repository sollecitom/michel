package sollecitom.michel.commands.codimango

import sollecitom.michel.core.CommandHandler
import sollecitom.michel.core.CommandModule
import sollecitom.michel.core.process.ProcessRegistry

/** Single-handler module exposing `codimango/run`. */
class CodimangoModule(
    private val processRegistry: ProcessRegistry = ProcessRegistry(),
) : CommandModule {
    override val namespace: String = CodimangoEvents.NAMESPACE
    override val handlers: List<CommandHandler> = listOf(
        CodimangoCommandHandler(processRegistry = processRegistry),
    )
}
