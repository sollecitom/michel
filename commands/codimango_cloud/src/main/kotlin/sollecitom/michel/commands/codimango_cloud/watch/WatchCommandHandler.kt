package sollecitom.michel.commands.codimango_cloud.watch

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import sollecitom.michel.commands.codimango_cloud.common.CodimangoApiClient
import sollecitom.michel.commands.codimango_cloud.common.CodimangoCloudConstants
import sollecitom.michel.commands.codimango_cloud.common.emitCloudError
import sollecitom.michel.core.Command
import sollecitom.michel.core.EventEmitter
import sollecitom.michel.core.HandlerResult
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.TypedCommandHandler
import sollecitom.michel.core.parsing.intOrDefault
import sollecitom.michel.core.parsing.str
import sollecitom.michel.core.process.ProcessExecutor
import java.io.File

/**
 * Polls `codimango api tasks show <task> --json` until `validation` reaches a terminal state
 * or the watch timeout elapses. Emits `progress` only on validation-state changes (not every
 * poll) to keep the output log tidy.
 */
class WatchCommandHandler(
    private val executor: ProcessExecutor = ProcessExecutor(),
) : TypedCommandHandler<WatchInvocation>() {

    private val json = Json { ignoreUnknownKeys = true }

    override val type: String = CodimangoCloudConstants.TYPE_WATCH

    override fun parse(raw: JsonObject): ParseResult<WatchInvocation> {
        val task = raw.str(CodimangoCloudConstants.FIELD_TASK)?.trim()
            ?: return ParseResult.Invalid("missing '${CodimangoCloudConstants.FIELD_TASK}'")
        if (task.isBlank()) return ParseResult.Invalid("'${CodimangoCloudConstants.FIELD_TASK}' must not be blank")
        val rootStr = raw.str(CodimangoCloudConstants.FIELD_ROOT)
            ?: return ParseResult.Invalid("missing '${CodimangoCloudConstants.FIELD_ROOT}'")
        val root = File(rootStr)
        if (!root.isDirectory) return ParseResult.Invalid("${CodimangoCloudConstants.FIELD_ROOT} not a directory")
        val watchTimeoutMin = raw.intOrDefault(
            CodimangoCloudConstants.FIELD_WATCH_TIMEOUT_MIN,
            CodimangoCloudConstants.DEFAULT_WATCH_TIMEOUT_MIN,
        )
        if (watchTimeoutMin !in 1..CodimangoCloudConstants.MAX_WATCH_TIMEOUT_MIN) {
            return ParseResult.Invalid(
                "${CodimangoCloudConstants.FIELD_WATCH_TIMEOUT_MIN} must be 1..${CodimangoCloudConstants.MAX_WATCH_TIMEOUT_MIN}",
            )
        }
        val pollIntervalSec = raw.intOrDefault(
            CodimangoCloudConstants.FIELD_POLL_INTERVAL_SEC,
            CodimangoCloudConstants.DEFAULT_POLL_INTERVAL_SEC.toInt(),
        ).toLong()
        return ParseResult.Valid(
            WatchInvocation(task, root.canonicalFile, watchTimeoutMin, pollIntervalSec),
        )
    }

    override fun execute(payload: WatchInvocation, command: Command, emitter: EventEmitter): HandlerResult {
        emitter.emit(command.id, "${CodimangoCloudConstants.TYPE_WATCH}.starting") {
            put(CodimangoCloudConstants.FIELD_TASK, payload.task)
            put(CodimangoCloudConstants.FIELD_WATCH_TIMEOUT_MIN, payload.watchTimeoutMin)
            put(CodimangoCloudConstants.FIELD_POLL_INTERVAL_SEC, payload.pollIntervalSec)
        }
        val api = CodimangoApiClient(executor, payload.root)
        val started = System.currentTimeMillis()
        val deadline = started + payload.watchTimeoutMin * 60_000L
        var lastValidation: String? = null
        while (System.currentTimeMillis() < deadline) {
            val result = api.call("tasks", "show", payload.task, "--json")
            if (result.exitCode != 0) {
                emitter.emitCloudError(
                    command.id,
                    CodimangoCloudConstants.TYPE_WATCH,
                    "codimango api tasks show failed during watch (exit ${result.exitCode})",
                    result.tail,
                )
                return HandlerResult.Continue
            }
            val parsed = runCatching { json.parseToJsonElement(result.stdout).jsonObject }.getOrNull()
            val validation = parsed?.str(CodimangoCloudConstants.FIELD_VALIDATION)
            if (validation != lastValidation) {
                emitter.emit(command.id, "${CodimangoCloudConstants.TYPE_WATCH}.progress") {
                    put(CodimangoCloudConstants.FIELD_VALIDATION, validation ?: "<unknown>")
                    put(CodimangoCloudConstants.FIELD_ELAPSED_SEC, (System.currentTimeMillis() - started) / 1000)
                }
                lastValidation = validation
            }
            if (validation != null && validation in CodimangoCloudConstants.TERMINAL_VALIDATION_STATES) {
                emitter.emit(command.id, "${CodimangoCloudConstants.TYPE_WATCH}.completed") {
                    put(CodimangoCloudConstants.FIELD_TASK, payload.task)
                    put(CodimangoCloudConstants.FIELD_VALIDATION, validation)
                    put(CodimangoCloudConstants.FIELD_ELAPSED_SEC, (System.currentTimeMillis() - started) / 1000)
                }
                return HandlerResult.Continue
            }
            try {
                Thread.sleep(payload.pollIntervalSec * 1000)
            } catch (_: InterruptedException) {
                emitter.emitCloudError(command.id, CodimangoCloudConstants.TYPE_WATCH, "watch interrupted")
                return HandlerResult.Continue
            }
        }
        emitter.emitCloudError(
            command.id,
            CodimangoCloudConstants.TYPE_WATCH,
            "watch timed out after ${payload.watchTimeoutMin} min",
        )
        return HandlerResult.Continue
    }
}

data class WatchInvocation(
    val task: String,
    val root: File,
    val watchTimeoutMin: Int,
    val pollIntervalSec: Long,
)
