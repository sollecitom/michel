package sollecitom.michel.commands.harbor

import sollecitom.michel.core.CommandHandler
import sollecitom.michel.core.CommandModule
import sollecitom.michel.core.process.ProcessRegistry

/** Single-handler module exposing `harbor/run`. */
class HarborModule(
    private val processRegistry: ProcessRegistry = ProcessRegistry(),
) : CommandModule {
    override val namespace: String = HarborEvents.NAMESPACE
    override val handlers: List<CommandHandler> = listOf(
        HarborCommandHandler(processRegistry = processRegistry),
    )
}
