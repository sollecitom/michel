package sollecitom.michel.commands.codimango_cloud.verdict

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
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
import sollecitom.michel.core.parsing.boolOrDefault
import sollecitom.michel.core.parsing.obj
import sollecitom.michel.core.parsing.str
import sollecitom.michel.core.process.ProcessExecutor
import java.io.File

/**
 * Pure-read verdict fetch: `codimango api tasks show --json` for headline validation/oracle/agents,
 * `tasks errors --json` for failures, and (optionally) `trials analysis <id>` for each failing trial.
 */
class VerdictCommandHandler(
    private val executor: ProcessExecutor = ProcessExecutor(),
) : TypedCommandHandler<VerdictInvocation>() {

    private val json = Json { ignoreUnknownKeys = true }

    override val type: String = CodimangoCloudConstants.TYPE_VERDICT

    override fun parse(raw: JsonObject): ParseResult<VerdictInvocation> {
        val task = raw.str(CodimangoCloudConstants.FIELD_TASK)?.trim()
            ?: return ParseResult.Invalid("missing '${CodimangoCloudConstants.FIELD_TASK}'")
        if (task.isBlank()) return ParseResult.Invalid("'${CodimangoCloudConstants.FIELD_TASK}' must not be blank")
        val rootStr = raw.str(CodimangoCloudConstants.FIELD_ROOT)
            ?: return ParseResult.Invalid("missing '${CodimangoCloudConstants.FIELD_ROOT}'")
        val root = File(rootStr)
        if (!root.isDirectory) return ParseResult.Invalid("${CodimangoCloudConstants.FIELD_ROOT} not a directory")
        return ParseResult.Valid(
            VerdictInvocation(
                task = task,
                root = root.canonicalFile,
                fetchFailureAnalyses = raw.boolOrDefault(
                    CodimangoCloudConstants.FIELD_FETCH_FAILURE_ANALYSES,
                    CodimangoCloudConstants.DEFAULT_FETCH_FAILURE_ANALYSES,
                ),
            ),
        )
    }

    override fun execute(payload: VerdictInvocation, command: Command, emitter: EventEmitter): HandlerResult {
        val api = CodimangoApiClient(executor, payload.root)

        val show = api.call("tasks", "show", payload.task, "--json")
        if (show.exitCode != 0) {
            emitter.emitCloudError(
                command.id,
                CodimangoCloudConstants.TYPE_VERDICT,
                "codimango api tasks show failed (exit ${show.exitCode})",
                show.tail,
            )
            return HandlerResult.Continue
        }
        val showJson = runCatching { json.parseToJsonElement(show.stdout).jsonObject }.getOrNull()

        val errors = api.call("tasks", "errors", payload.task, "--json")
        // errors call may return empty / non-zero if no failures; tolerate
        val errorsJson = runCatching { json.parseToJsonElement(errors.stdout).jsonObject }.getOrNull()

        emitter.emit(command.id, "${CodimangoCloudConstants.TYPE_VERDICT}.completed") {
            put(CodimangoCloudConstants.FIELD_TASK, payload.task)
            put(
                CodimangoCloudConstants.FIELD_TASK_URL,
                "${CodimangoCloudConstants.TASK_URL_BASE}/${payload.task}",
            )
            appendShow(this, showJson)
            appendErrors(this, errorsJson)
            if (payload.fetchFailureAnalyses) {
                appendFailureAnalyses(this, payload, api, errorsJson)
            }
        }
        return HandlerResult.Continue
    }

    private fun appendShow(builder: JsonObjectBuilder, show: JsonObject?) {
        show ?: return
        show.str(CodimangoCloudConstants.FIELD_VALIDATION)?.let {
            builder.put(CodimangoCloudConstants.FIELD_VALIDATION, it)
        }
        show.str(CodimangoCloudConstants.FIELD_ORACLE)?.let {
            builder.put(CodimangoCloudConstants.FIELD_ORACLE, it)
        }
        show["agents"]?.let { builder.put(CodimangoCloudConstants.FIELD_AGENT_RESULTS, it) }
    }

    private fun appendErrors(builder: JsonObjectBuilder, errorsJson: JsonObject?) {
        errorsJson ?: return
        builder.put(CodimangoCloudConstants.FIELD_FAILURES, errorsJson)
    }

    private fun appendFailureAnalyses(
        builder: JsonObjectBuilder,
        payload: VerdictInvocation,
        api: CodimangoApiClient,
        errorsJson: JsonObject?,
    ) {
        val trialIds = parseTrialIds(errorsJson)
        if (trialIds.isEmpty()) return
        builder.put(
            CodimangoCloudConstants.FIELD_TRIALS,
            buildJsonArray {
                for (trialId in trialIds) {
                    val analysis = api.call("trials", "analysis", trialId)
                    add(buildJsonObject {
                        put("trial_id", trialId)
                        put(
                            CodimangoCloudConstants.FIELD_ANALYSIS,
                            analysis.stdout.take(8_000),
                        )
                    })
                }
            },
        )
    }

    private fun parseTrialIds(errorsJson: JsonObject?): List<String> {
        errorsJson ?: return emptyList()
        val ids = mutableListOf<String>()
        // Best-effort across known shapes — exact schema is documented in the codimango docs.
        errorsJson.obj("failures")?.values?.forEach { v ->
            (v as? JsonObject)?.str("trial_id")?.let(ids::add)
        }
        if (ids.isEmpty()) {
            (errorsJson["trials"] as? JsonArray)?.forEach { e ->
                (e as? JsonObject)?.str("trial_id")?.let(ids::add)
            }
        }
        return ids
    }
}

data class VerdictInvocation(
    val task: String,
    val root: File,
    val fetchFailureAnalyses: Boolean,
)
