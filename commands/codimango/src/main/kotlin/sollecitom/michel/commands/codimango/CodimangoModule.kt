package sollecitom.michel.commands.codimango

import sollecitom.michel.core.CommandHandler
import sollecitom.michel.core.CommandModule
import sollecitom.michel.core.process.ProcessExecutor
import sollecitom.michel.core.process.ProcessRegistry

/** Module exposing `codimango/run` and `codimango/ai-review`. */
class CodimangoModule(
    private val processRegistry: ProcessRegistry = ProcessRegistry(),
    private val executor: ProcessExecutor = ProcessExecutor(),
) : CommandModule {
    override val namespace: String = CodimangoEvents.NAMESPACE
    override val handlers: List<CommandHandler> = listOf(
        CodimangoCommandHandler(processRegistry = processRegistry),
        AiReviewCommandHandler(executor = executor),
    )
}
