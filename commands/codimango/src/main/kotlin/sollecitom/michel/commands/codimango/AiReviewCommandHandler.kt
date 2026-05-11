package sollecitom.michel.commands.codimango

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import sollecitom.michel.core.Command
import sollecitom.michel.core.EventEmitter
import sollecitom.michel.core.HandlerResult
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.TypedCommandHandler
import sollecitom.michel.core.process.ProcessCommandRunner
import sollecitom.michel.core.process.ProcessExecutor
import sollecitom.michel.core.process.ProcessSpec

/**
 * Invokes `codimango bench ai-review <skill> -p <task>` from a task-collection root.
 *
 * Spawning ai-review through Michel (instead of from a parent Claude Code session) avoids
 * the macOS sandbox-exec nesting denial that hits when metacode tries to `sandbox_apply`
 * from inside an already-sandboxed parent process.
 *
 * Self-contained — handler holds no global state; each command carries its `root` and `task`.
 */
class AiReviewCommandHandler(
    executor: ProcessExecutor = ProcessExecutor(),
    private val parser: AiReviewCommandParser = AiReviewCommandParser(),
    private val tailLines: Int = AiReviewEvents.DEFAULT_TAIL_LINES,
) : TypedCommandHandler<AiReviewInvocation>() {

    private val runner = ProcessCommandRunner(AiReviewEvents.EVENT_NAMESPACE, executor)

    override val type: String = AiReviewEvents.TYPE

    override fun parse(raw: JsonObject): ParseResult<AiReviewInvocation> = parser.parse(raw)

    override fun execute(payload: AiReviewInvocation, command: Command, emitter: EventEmitter): HandlerResult {
        runner.run(
            commandId = command.id,
            emitter = emitter,
            spec = ProcessSpec(
                argv = payload.argv,
                workingDir = payload.workingDir,
                timeoutMs = payload.timeoutSec * 1000L,
                tailLines = tailLines,
            ),
            onStartingExtras = {
                put(AiReviewEvents.FIELD_CWD, payload.workingDir.absolutePath)
                put(AiReviewEvents.FIELD_TASK, payload.task)
                put(AiReviewEvents.FIELD_SKILL, payload.skill)
                put(AiReviewEvents.FIELD_TIMEOUT_SEC, payload.timeoutSec)
                put(AiReviewEvents.FIELD_ARGV, buildJsonArray { payload.argv.forEach { add(it) } })
            },
        )
        return HandlerResult.Continue
    }
}
