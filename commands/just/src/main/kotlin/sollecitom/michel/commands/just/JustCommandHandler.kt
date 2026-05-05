package sollecitom.michel.commands.just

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
 * Invokes the `just` task runner (https://github.com/casey/just) in a working directory
 * specified by the command. Self-contained — handler holds no global state.
 *
 * See [JustInvocation] for the typed payload + parser. Standardized event lifecycle is
 * provided by [ProcessCommandRunner].
 *
 * Payload fields and event names: see [JustEvents].
 */
class JustCommandHandler(
    executor: ProcessExecutor = ProcessExecutor(),
    private val parser: JustCommandParser = JustCommandParser(),
    private val tailLines: Int = JustEvents.DEFAULT_TAIL_LINES,
) : TypedCommandHandler<JustInvocation>() {

    private val runner = ProcessCommandRunner(JustEvents.TYPE, executor)

    override val type: String = JustEvents.TYPE

    override fun parse(raw: JsonObject): ParseResult<JustInvocation> = parser.parse(raw)

    override fun execute(payload: JustInvocation, command: Command, emitter: EventEmitter): HandlerResult {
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
                put(JustEvents.FIELD_CWD, payload.workingDir.absolutePath)
                put(JustEvents.FIELD_ARGV, buildJsonArray { payload.argv.forEach { add(it) } })
                put(JustEvents.FIELD_TIMEOUT_SEC, payload.timeoutSec)
            },
        )
        return HandlerResult.Continue
    }
}
