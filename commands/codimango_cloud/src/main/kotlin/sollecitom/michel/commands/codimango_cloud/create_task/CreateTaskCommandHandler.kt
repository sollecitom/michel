package sollecitom.michel.commands.codimango_cloud.create_task

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import sollecitom.michel.commands.codimango_cloud.common.CodimangoApiClient
import sollecitom.michel.commands.codimango_cloud.common.CodimangoCloudConstants
import sollecitom.michel.commands.codimango_cloud.common.emitCloudError
import sollecitom.michel.core.Command
import sollecitom.michel.core.EventEmitter
import sollecitom.michel.core.HandlerResult
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.TypedCommandHandler
import sollecitom.michel.core.parsing.str
import sollecitom.michel.core.process.ProcessExecutor
import java.io.File

/**
 * Idempotent import check. Calls `codimango api tasks show <task>`:
 *  - exit 0 → emit `created` with `no_op=true`. Task is already imported.
 *  - exit [CodimangoCloudConstants.EXIT_NOT_FOUND] (4) → emit `manual_action_required` with the
 *    web-UI URL and a one-line "after you import, re-queue this command" instruction.
 *  - any other exit → emit `error` with the process tail.
 *
 * The literal task slug from the payload is echoed verbatim in every event.
 */
class CreateTaskCommandHandler(
    private val executor: ProcessExecutor = ProcessExecutor(),
) : TypedCommandHandler<CreateTaskInvocation>() {

    override val type: String = CodimangoCloudConstants.TYPE_CREATE_TASK

    override fun parse(raw: JsonObject): ParseResult<CreateTaskInvocation> {
        val task = raw.str(CodimangoCloudConstants.FIELD_TASK)?.trim()
            ?: return ParseResult.Invalid("missing '${CodimangoCloudConstants.FIELD_TASK}'")
        if (task.isBlank()) return ParseResult.Invalid("'${CodimangoCloudConstants.FIELD_TASK}' must not be blank")
        val rootStr = raw.str(CodimangoCloudConstants.FIELD_ROOT)
            ?: return ParseResult.Invalid("missing '${CodimangoCloudConstants.FIELD_ROOT}'")
        val root = File(rootStr)
        if (!root.isDirectory) {
            return ParseResult.Invalid("${CodimangoCloudConstants.FIELD_ROOT} not a directory: $rootStr")
        }
        return ParseResult.Valid(CreateTaskInvocation(task = task, root = root.canonicalFile))
    }

    override fun execute(payload: CreateTaskInvocation, command: Command, emitter: EventEmitter): HandlerResult {
        val api = CodimangoApiClient(executor, payload.root)
        val result = api.call("tasks", "show", payload.task, "--json")
        when (result.exitCode) {
            0 -> emitCreated(command.id, emitter, payload)
            CodimangoCloudConstants.EXIT_NOT_FOUND -> emitManualActionRequired(command.id, emitter, payload)
            else -> emitter.emitCloudError(
                command.id,
                CodimangoCloudConstants.TYPE_CREATE_TASK,
                "codimango api tasks show failed (exit ${result.exitCode})",
                result.tail,
            )
        }
        return HandlerResult.Continue
    }

    private fun emitCreated(commandId: String, emitter: EventEmitter, payload: CreateTaskInvocation) {
        emitter.emit(commandId, "${CodimangoCloudConstants.TYPE_CREATE_TASK}.created") {
            put(CodimangoCloudConstants.FIELD_TASK, payload.task)
            put(
                CodimangoCloudConstants.FIELD_TASK_URL,
                "${CodimangoCloudConstants.TASK_URL_BASE}/${payload.task}",
            )
            put("no_op", true)
        }
    }

    private fun emitManualActionRequired(commandId: String, emitter: EventEmitter, payload: CreateTaskInvocation) {
        emitter.emit(commandId, "${CodimangoCloudConstants.TYPE_CREATE_TASK}.manual_action_required") {
            put(CodimangoCloudConstants.FIELD_TASK, payload.task)
            put(
                CodimangoCloudConstants.FIELD_MESSAGE,
                "Task '${payload.task}' is not imported into Codimango.",
            )
            put(
                CodimangoCloudConstants.FIELD_ACTION,
                "Open ${CodimangoCloudConstants.ADD_TASK_URL} -> click 'Add task' -> point at the GitHub repo containing '${payload.task}'.",
            )
            put(
                CodimangoCloudConstants.FIELD_AFTER,
                "Re-queue this same '${CodimangoCloudConstants.TYPE_CREATE_TASK}' command (or the parent '${CodimangoCloudConstants.TYPE_RUN}' command) once import is complete.",
            )
        }
    }
}

data class CreateTaskInvocation(val task: String, val root: File)
