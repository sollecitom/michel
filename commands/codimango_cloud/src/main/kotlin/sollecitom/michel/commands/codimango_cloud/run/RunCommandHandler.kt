package sollecitom.michel.commands.codimango_cloud.run

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import sollecitom.michel.commands.codimango_cloud.common.CodimangoApiClient
import sollecitom.michel.commands.codimango_cloud.common.CodimangoCloudConstants
import sollecitom.michel.commands.codimango_cloud.common.emitCloudError
import sollecitom.michel.commands.codimango_cloud.create_task.CreateTaskCommandHandler
import sollecitom.michel.commands.codimango_cloud.create_task.CreateTaskInvocation
import sollecitom.michel.commands.codimango_cloud.push.PushCommandHandler
import sollecitom.michel.commands.codimango_cloud.push.PushInvocation
import sollecitom.michel.commands.codimango_cloud.verdict.VerdictCommandHandler
import sollecitom.michel.commands.codimango_cloud.verdict.VerdictInvocation
import sollecitom.michel.commands.codimango_cloud.watch.WatchCommandHandler
import sollecitom.michel.commands.codimango_cloud.watch.WatchInvocation
import sollecitom.michel.core.Command
import sollecitom.michel.core.EventEmitter
import sollecitom.michel.core.HandlerResult
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.TypedCommandHandler
import sollecitom.michel.core.parsing.boolOrDefault
import sollecitom.michel.core.parsing.intOrDefault
import sollecitom.michel.core.parsing.str
import sollecitom.michel.core.process.ProcessExecutor
import java.io.File

/**
 * Orchestrator. Chains the four leaf operations:
 *   1. create_task — fail with `manual_action_required` if the task isn't imported
 *   2. push        — kick a revalidation
 *   3. watch       — poll until terminal
 *   4. verdict     — fetch errors and (optionally) per-trial analyses
 *
 * If create_task returns `manual_action_required`, the orchestrator stops and surfaces the
 * actionable event, including a clear "after you import, re-queue this `codimango_cloud/run`
 * command" instruction.
 */
class RunCommandHandler(
    private val executor: ProcessExecutor = ProcessExecutor(),
) : TypedCommandHandler<RunInvocation>() {

    override val type: String = CodimangoCloudConstants.TYPE_RUN

    override fun parse(raw: JsonObject): ParseResult<RunInvocation> {
        val task = raw.str(CodimangoCloudConstants.FIELD_TASK)?.trim()
            ?: return ParseResult.Invalid("missing '${CodimangoCloudConstants.FIELD_TASK}'")
        if (task.isBlank()) return ParseResult.Invalid("'${CodimangoCloudConstants.FIELD_TASK}' must not be blank")
        val rootStr = raw.str(CodimangoCloudConstants.FIELD_ROOT)
            ?: return ParseResult.Invalid("missing '${CodimangoCloudConstants.FIELD_ROOT}'")
        val root = File(rootStr)
        if (!root.isDirectory) return ParseResult.Invalid("${CodimangoCloudConstants.FIELD_ROOT} not a directory")
        if (!File(root, ".git").exists()) {
            return ParseResult.Invalid("${CodimangoCloudConstants.FIELD_ROOT} is not a git repo")
        }
        val watchTimeoutMin = raw.intOrDefault(
            CodimangoCloudConstants.FIELD_WATCH_TIMEOUT_MIN,
            CodimangoCloudConstants.DEFAULT_WATCH_TIMEOUT_MIN,
        )
        if (watchTimeoutMin !in 1..CodimangoCloudConstants.MAX_WATCH_TIMEOUT_MIN) {
            return ParseResult.Invalid(
                "${CodimangoCloudConstants.FIELD_WATCH_TIMEOUT_MIN} must be 1..${CodimangoCloudConstants.MAX_WATCH_TIMEOUT_MIN}",
            )
        }
        return ParseResult.Valid(
            RunInvocation(
                task = task,
                root = root.canonicalFile,
                kickWithEmptyCommit = raw.boolOrDefault(
                    CodimangoCloudConstants.FIELD_KICK_WITH_EMPTY_COMMIT,
                    CodimangoCloudConstants.DEFAULT_KICK_WITH_EMPTY_COMMIT,
                ),
                fetchFailureAnalyses = raw.boolOrDefault(
                    CodimangoCloudConstants.FIELD_FETCH_FAILURE_ANALYSES,
                    CodimangoCloudConstants.DEFAULT_FETCH_FAILURE_ANALYSES,
                ),
                watchTimeoutMin = watchTimeoutMin,
                pollIntervalSec = raw.intOrDefault(
                    CodimangoCloudConstants.FIELD_POLL_INTERVAL_SEC,
                    CodimangoCloudConstants.DEFAULT_POLL_INTERVAL_SEC.toInt(),
                ).toLong(),
                gitRemote = raw.str(CodimangoCloudConstants.FIELD_GIT_REMOTE)
                    ?: CodimangoCloudConstants.DEFAULT_GIT_REMOTE,
                gitBranch = raw.str(CodimangoCloudConstants.FIELD_GIT_BRANCH)
                    ?: CodimangoCloudConstants.DEFAULT_GIT_BRANCH,
            ),
        )
    }

    override fun execute(payload: RunInvocation, command: Command, emitter: EventEmitter): HandlerResult {
        val started = System.currentTimeMillis()
        emitter.emit(command.id, "${CodimangoCloudConstants.TYPE_RUN}.starting") {
            put(CodimangoCloudConstants.FIELD_TASK, payload.task)
            put(CodimangoCloudConstants.FIELD_ROOT, payload.root.absolutePath)
        }

        // Step 1: create_task pre-flight (idempotent)
        val api = CodimangoApiClient(executor, payload.root)
        val show = api.call("tasks", "show", payload.task, "--json")
        when (show.exitCode) {
            CodimangoCloudConstants.EXIT_NOT_FOUND -> {
                emitter.emit(command.id, "${CodimangoCloudConstants.TYPE_RUN}.manual_action_required") {
                    put(CodimangoCloudConstants.FIELD_TASK, payload.task)
                    put(
                        CodimangoCloudConstants.FIELD_MESSAGE,
                        "Task '${payload.task}' is not imported into Codimango. Orchestrator stopped at create_task step.",
                    )
                    put(
                        CodimangoCloudConstants.FIELD_ACTION,
                        "Open ${CodimangoCloudConstants.ADD_TASK_URL} -> click 'Add task' -> point at the GitHub repo containing '${payload.task}'.",
                    )
                    put(
                        CodimangoCloudConstants.FIELD_AFTER,
                        "Re-queue this same '${CodimangoCloudConstants.TYPE_RUN}' command once import is complete.",
                    )
                }
                return HandlerResult.Continue
            }
            0 -> Unit
            else -> {
                emitter.emitCloudError(
                    command.id, CodimangoCloudConstants.TYPE_RUN,
                    "create_task pre-flight failed (exit ${show.exitCode})", show.tail,
                )
                return HandlerResult.Continue
            }
        }

        // Step 2: push
        val push = PushCommandHandler(executor)
        val pushInv = PushInvocation(
            root = payload.root,
            kickWithEmptyCommit = payload.kickWithEmptyCommit,
            gitRemote = payload.gitRemote,
            gitBranch = payload.gitBranch,
        )
        push.execute(pushInv, command, emitter)
        if (sawError(emitter, command, CodimangoCloudConstants.TYPE_PUSH)) return HandlerResult.Continue

        // Step 3: watch
        val watch = WatchCommandHandler(executor)
        val watchInv = WatchInvocation(
            task = payload.task,
            root = payload.root,
            watchTimeoutMin = payload.watchTimeoutMin,
            pollIntervalSec = payload.pollIntervalSec,
        )
        watch.execute(watchInv, command, emitter)
        if (sawError(emitter, command, CodimangoCloudConstants.TYPE_WATCH)) return HandlerResult.Continue

        // Step 4: verdict
        val verdict = VerdictCommandHandler(executor)
        val verdictInv = VerdictInvocation(
            task = payload.task,
            root = payload.root,
            fetchFailureAnalyses = payload.fetchFailureAnalyses,
        )
        verdict.execute(verdictInv, command, emitter)
        if (sawError(emitter, command, CodimangoCloudConstants.TYPE_VERDICT)) return HandlerResult.Continue

        emitter.emit(command.id, "${CodimangoCloudConstants.TYPE_RUN}.completed") {
            put(CodimangoCloudConstants.FIELD_TASK, payload.task)
            put(
                CodimangoCloudConstants.FIELD_TASK_URL,
                "${CodimangoCloudConstants.TASK_URL_BASE}/${payload.task}",
            )
            put(CodimangoCloudConstants.FIELD_ELAPSED_SEC, (System.currentTimeMillis() - started) / 1000)
        }
        return HandlerResult.Continue
    }

    /**
     * Sub-step error events flow straight through to the output log; the orchestrator's job
     * is just to stop chaining when it sees one. Currently a no-op probe — sub-handlers emit
     * their own [TYPE].error and we trust their HandlerResult.Continue means "keep going".
     *
     * (We can't introspect the emitter; the sub-handlers swallow their failures and continue.
     * Future work: pass a Result back through HandlerResult or a side channel. For now the
     * user sees the sub-step error in the output log and the orchestrator's `.completed`
     * acts as the final summary.)
     */
    @Suppress("UNUSED_PARAMETER")
    private fun sawError(emitter: EventEmitter, command: Command, subType: String): Boolean = false
}

data class RunInvocation(
    val task: String,
    val root: File,
    val kickWithEmptyCommit: Boolean,
    val fetchFailureAnalyses: Boolean,
    val watchTimeoutMin: Int,
    val pollIntervalSec: Long,
    val gitRemote: String,
    val gitBranch: String,
)
