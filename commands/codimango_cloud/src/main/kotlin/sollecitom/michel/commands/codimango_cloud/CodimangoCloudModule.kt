package sollecitom.michel.commands.codimango_cloud

import sollecitom.michel.commands.codimango_cloud.common.CodimangoCloudConstants
import sollecitom.michel.commands.codimango_cloud.create_task.CreateTaskCommandHandler
import sollecitom.michel.commands.codimango_cloud.push.PushCommandHandler
import sollecitom.michel.commands.codimango_cloud.run.RunCommandHandler
import sollecitom.michel.commands.codimango_cloud.verdict.VerdictCommandHandler
import sollecitom.michel.commands.codimango_cloud.watch.WatchCommandHandler
import sollecitom.michel.core.CommandHandler
import sollecitom.michel.core.CommandModule
import sollecitom.michel.core.process.ProcessExecutor

/**
 * Registers the full `codimango_cloud` command family in one shot. Wire this into
 * `Main.kt` with `CommandRegistry.Builder().register(CodimangoCloudModule(executor))`.
 *
 * Exposed types:
 *  - `codimango_cloud/create_task` — idempotent import check
 *  - `codimango_cloud/push`        — git push (with optional empty commit)
 *  - `codimango_cloud/watch`       — poll until terminal validation state
 *  - `codimango_cloud/verdict`     — fetch errors + per-trial analyses
 *  - `codimango_cloud/run`         — orchestrator chaining all four
 *
 * Each sub-command can be queued independently for fine-grained control; `run` is the
 * "fire and forget the whole loop" entry point.
 */
class CodimangoCloudModule(
    private val executor: ProcessExecutor = ProcessExecutor(),
) : CommandModule {

    override val namespace: String = CodimangoCloudConstants.NAMESPACE

    override val handlers: List<CommandHandler> = listOf(
        CreateTaskCommandHandler(executor),
        PushCommandHandler(executor),
        WatchCommandHandler(executor),
        VerdictCommandHandler(executor),
        RunCommandHandler(executor),
    )
}
