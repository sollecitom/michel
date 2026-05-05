package sollecitom.michel.commands.harbor

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.parsing.boolOrDefault
import sollecitom.michel.core.parsing.intOrDefault
import sollecitom.michel.core.parsing.obj
import sollecitom.michel.core.parsing.str
import java.io.File

/** Validated payload of a harbor command. Built by [HarborCommandParser]. */
data class HarborInvocation(
    /**
     * Project root: where the harbor binary is invoked, where `task` is looked up,
     * and where the `jobs/` output directory lives. Comes from the command's `root` field.
     */
    val root: File,
    val task: String,
    val agent: String,
    val model: String?,
    val k: Int,
    val n: Int,
    val forceBuild: Boolean,
    val agentKwargs: Map<String, String>,
)

/**
 * Parses a harbor command's raw JSON into a [HarborInvocation], or reports a [ParseResult.Invalid].
 *
 * Required payload fields:
 *  - `root`: absolute path to the project root where harbor operates. Must be a directory.
 *  - `task`: name of an instance directory under `root`.
 *
 * Validated:
 *  - `agent` must be in [allowedAgents].
 *  - `k` and `n` must be in `1..[maxK]` / `1..[maxN]`.
 *  - `model` is optional — required by `terminus-2` / `claude-code` agents at trial time
 *    (harbor itself enforces that), not by Michel.
 */
class HarborCommandParser(
    private val allowedAgents: Set<String> = HarborEvents.ALLOWED_AGENTS,
    private val maxK: Int = HarborEvents.MAX_K,
    private val maxN: Int = HarborEvents.MAX_N,
) {

    fun parse(raw: JsonObject): ParseResult<HarborInvocation> {
        val rootStr = raw.str(HarborEvents.FIELD_ROOT)
            ?: return ParseResult.Invalid(
                "missing '${HarborEvents.FIELD_ROOT}' (absolute path to the project root where harbor runs)",
            )
        val root = File(rootStr)
        if (!root.isDirectory) {
            return ParseResult.Invalid("${HarborEvents.FIELD_ROOT} not a directory: $rootStr")
        }

        val task = raw.str(HarborEvents.FIELD_TASK)
            ?: return ParseResult.Invalid("missing '${HarborEvents.FIELD_TASK}'")
        if (!File(root, task).isDirectory) {
            return ParseResult.Invalid("${HarborEvents.FIELD_TASK} folder does not exist under root: $task")
        }

        val agent = raw.str(HarborEvents.FIELD_AGENT) ?: HarborEvents.DEFAULT_AGENT
        if (agent !in allowedAgents) {
            return ParseResult.Invalid(
                "${HarborEvents.FIELD_AGENT} must be one of $allowedAgents, was '$agent'",
            )
        }

        val k = raw.intOrDefault(HarborEvents.FIELD_K, HarborEvents.DEFAULT_K)
        if (k !in 1..maxK) return ParseResult.Invalid("${HarborEvents.FIELD_K} must be 1..$maxK")

        val n = raw.intOrDefault(HarborEvents.FIELD_N, HarborEvents.DEFAULT_N)
        if (n !in 1..maxN) return ParseResult.Invalid("${HarborEvents.FIELD_N} must be 1..$maxN")

        val model = raw.str(HarborEvents.FIELD_MODEL)
        val forceBuild = raw.boolOrDefault(HarborEvents.FIELD_FORCE_BUILD, false)
        val kwargs = parseAgentKwargs(raw.obj(HarborEvents.FIELD_AGENT_KWARGS))

        return ParseResult.Valid(
            HarborInvocation(
                root = root.canonicalFile,
                task = task,
                agent = agent,
                model = model,
                k = k,
                n = n,
                forceBuild = forceBuild,
                agentKwargs = kwargs,
            ),
        )
    }

    private fun parseAgentKwargs(obj: JsonObject?): Map<String, String> =
        obj?.entries?.mapNotNull { (key, value) ->
            (value as? JsonPrimitive)?.let { key to it.content }
        }?.toMap()
            ?: emptyMap()
}

/**
 * Builds the argv passed to the harbor CLI from a parsed [HarborInvocation].
 *
 * Harbor doesn't expose `force_build` directly — we synthesize a `--config` JSON file at
 * [forceBuildConfigPath] and pass it via `--config` when [HarborInvocation.forceBuild] is set.
 */
class HarborArgvBuilder(
    private val forceBuildConfigPath: File,
) {

    fun build(invocation: HarborInvocation): List<String> {
        val argv = mutableListOf(
            "harbor", "run",
            "-p", invocation.task,
            "-a", invocation.agent,
            "-k", invocation.k.toString(),
            "-n", invocation.n.toString(),
        )
        invocation.model?.let { argv += listOf("-m", it) }
        if (invocation.forceBuild) {
            forceBuildConfigPath.writeText(FORCE_BUILD_CONFIG)
            argv += listOf("--config", forceBuildConfigPath.absolutePath)
        }
        for ((key, value) in invocation.agentKwargs) {
            argv += listOf("--ak", "$key=$value")
        }
        return argv
    }

    private companion object {
        const val FORCE_BUILD_CONFIG = """{"environment":{"force_build":true}}"""
    }
}
