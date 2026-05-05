package sollecitom.michel.commands.codimango_cloud.push

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import sollecitom.michel.commands.codimango_cloud.common.CodimangoCloudConstants
import sollecitom.michel.commands.codimango_cloud.common.emitCloudError
import sollecitom.michel.core.Command
import sollecitom.michel.core.EventEmitter
import sollecitom.michel.core.HandlerResult
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.TypedCommandHandler
import sollecitom.michel.core.parsing.boolOrDefault
import sollecitom.michel.core.parsing.str
import sollecitom.michel.core.process.ProcessExecutor
import sollecitom.michel.core.process.ProcessSpec
import java.io.File

/**
 * Triggers a Codimango cloud revalidation by pushing the local repo. Optionally creates an
 * empty commit first to dodge the silent-push bug documented in the workplace thread.
 */
class PushCommandHandler(
    private val executor: ProcessExecutor = ProcessExecutor(),
) : TypedCommandHandler<PushInvocation>() {

    override val type: String = CodimangoCloudConstants.TYPE_PUSH

    override fun parse(raw: JsonObject): ParseResult<PushInvocation> {
        val rootStr = raw.str(CodimangoCloudConstants.FIELD_ROOT)
            ?: return ParseResult.Invalid("missing '${CodimangoCloudConstants.FIELD_ROOT}'")
        val root = File(rootStr)
        if (!root.isDirectory) return ParseResult.Invalid("${CodimangoCloudConstants.FIELD_ROOT} not a directory")
        if (!File(root, ".git").exists()) {
            return ParseResult.Invalid("${CodimangoCloudConstants.FIELD_ROOT} is not a git repo")
        }
        return ParseResult.Valid(
            PushInvocation(
                root = root.canonicalFile,
                kickWithEmptyCommit = raw.boolOrDefault(
                    CodimangoCloudConstants.FIELD_KICK_WITH_EMPTY_COMMIT,
                    CodimangoCloudConstants.DEFAULT_KICK_WITH_EMPTY_COMMIT,
                ),
                gitRemote = raw.str(CodimangoCloudConstants.FIELD_GIT_REMOTE)
                    ?: CodimangoCloudConstants.DEFAULT_GIT_REMOTE,
                gitBranch = raw.str(CodimangoCloudConstants.FIELD_GIT_BRANCH)
                    ?: CodimangoCloudConstants.DEFAULT_GIT_BRANCH,
            ),
        )
    }

    override fun execute(payload: PushInvocation, command: Command, emitter: EventEmitter): HandlerResult {
        emitter.emit(command.id, "${CodimangoCloudConstants.TYPE_PUSH}.starting") {
            put(CodimangoCloudConstants.FIELD_GIT_REMOTE, payload.gitRemote)
            put(CodimangoCloudConstants.FIELD_GIT_BRANCH, payload.gitBranch)
            put(CodimangoCloudConstants.FIELD_KICK_WITH_EMPTY_COMMIT, payload.kickWithEmptyCommit)
        }
        if (payload.kickWithEmptyCommit) {
            val r = executor.execute(
                ProcessSpec(
                    argv = listOf("git", "commit", "--allow-empty", "-m", "trigger codimango revalidation"),
                    workingDir = payload.root,
                    timeoutMs = CodimangoCloudConstants.GIT_TIMEOUT_MS,
                ),
            )
            if (r.exitCode != 0) {
                emitter.emitCloudError(
                    command.id,
                    CodimangoCloudConstants.TYPE_PUSH,
                    "git commit --allow-empty failed (exit ${r.exitCode})",
                    r.tail,
                )
                return HandlerResult.Continue
            }
        }
        val push = executor.execute(
            ProcessSpec(
                argv = listOf("git", "push", payload.gitRemote, payload.gitBranch),
                workingDir = payload.root,
                timeoutMs = CodimangoCloudConstants.GIT_TIMEOUT_MS,
            ),
        )
        if (push.exitCode != 0) {
            emitter.emitCloudError(
                command.id,
                CodimangoCloudConstants.TYPE_PUSH,
                "git push failed (exit ${push.exitCode})",
                push.tail,
            )
            return HandlerResult.Continue
        }
        emitter.emit(command.id, "${CodimangoCloudConstants.TYPE_PUSH}.completed") {
            put(CodimangoCloudConstants.FIELD_GIT_REMOTE, payload.gitRemote)
            put(CodimangoCloudConstants.FIELD_GIT_BRANCH, payload.gitBranch)
        }
        return HandlerResult.Continue
    }
}

data class PushInvocation(
    val root: File,
    val kickWithEmptyCommit: Boolean,
    val gitRemote: String,
    val gitBranch: String,
)
