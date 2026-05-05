package sollecitom.michel.commands.control

import sollecitom.michel.core.CommandHandler
import sollecitom.michel.core.CommandModule
import sollecitom.michel.core.InFlightRegistry

/**
 * Single-namespace module exposing `control/cancel` and `control/list_inflight`.
 *
 * Wired in `Main.kt` with the shared [InFlightRegistry] so the cancel handler can find the
 * target command's `CompletableFuture` and interrupt the virtual thread running it.
 */
class ControlModule(
    private val inFlightRegistry: InFlightRegistry,
) : CommandModule {
    override val namespace: String = ControlEvents.NAMESPACE
    override val handlers: List<CommandHandler> = listOf(
        CancelCommandHandler(inFlightRegistry),
        ListInflightCommandHandler(inFlightRegistry),
    )
}
