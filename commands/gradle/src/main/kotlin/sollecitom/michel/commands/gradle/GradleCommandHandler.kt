package sollecitom.michel.commands.gradle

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
 * Invokes a Gradle wrapper (`./gradlew` by default) in a working directory specified by the
 * command. The handler holds no global "project root" — each command is self-contained.
 *
 * See [GradleInvocation] for the typed payload + parser. Standardized event lifecycle is
 * provided by [ProcessCommandRunner].
 *
 * Payload fields and event names: see [GradleEvents].
 */
class GradleCommandHandler(
    executor: ProcessExecutor = ProcessExecutor(),
    private val parser: GradleCommandParser = GradleCommandParser(),
    private val tailLines: Int = GradleEvents.DEFAULT_TAIL_LINES,
) : TypedCommandHandler<GradleInvocation>() {

    private val runner = ProcessCommandRunner(GradleEvents.TYPE, executor)

    override val type: String = GradleEvents.TYPE

    override fun parse(raw: JsonObject): ParseResult<GradleInvocation> = parser.parse(raw)

    override fun execute(payload: GradleInvocation, command: Command, emitter: EventEmitter): HandlerResult {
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
                put(GradleEvents.FIELD_CWD, payload.workingDir.absolutePath)
                put(GradleEvents.FIELD_ARGV, buildJsonArray { payload.argv.forEach { add(it) } })
                put(GradleEvents.FIELD_TIMEOUT_SEC, payload.timeoutSec)
            },
        )
        return HandlerResult.Continue
    }
}
