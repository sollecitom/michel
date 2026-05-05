package sollecitom.michel.commands.codimango

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.parsing.boolOrDefault
import sollecitom.michel.core.parsing.intOrDefault
import sollecitom.michel.core.parsing.obj
import sollecitom.michel.core.parsing.str
import java.io.File

/** Validated payload of a codimango command. Built by [CodimangoCommandParser]. */
data class CodimangoInvocation(
    /**
     * Project root: where the codimango binary is invoked, where `task` is looked up,
     * and where the `jobs/` output directory lives. Comes from the command's `root` field.
     */
    val root: File,
    val task: String,
    val agent: String,
    val model: String?,
    val k: Int,
    val forceRebuild: Boolean,
    val verbose: Boolean,
    val metacodeVersion: String?,
    val environmentType: String,
    val agentKwargs: Map<String, String>,
    val env: Map<String, String>,
    /**
     * Names of env vars Michel should resolve from its own process env at exec time and
     * forward into the codimango/container env via `-e NAME=VALUE`. The **values** are never
     * in the command payload, the input log, or any event — only the names appear, and the
     * values are emitted in the run_starting argv as `<redacted>`.
     *
     * Use this for secrets (API keys, tokens) instead of [env].
     */
    val envPassthrough: List<String>,
    val mounts: List<String>,
)

/**
 * Parses a codimango command's raw JSON into a [CodimangoInvocation], or reports a
 * [ParseResult.Invalid].
 *
 * Required payload fields:
 *  - `root`: absolute path to the project root where codimango operates. Must be a directory.
 *  - `task`: name of an instance directory under `root`.
 *
 * Validated:
 *  - `agent` must be in [allowedAgents] (oracle, claude-code, codex, opencode, metacode).
 *  - `k` must be in `1..[maxK]`.
 *  - `environment_type` must be `docker` or `daytona`.
 *  - `model` is optional — required by certain agents at trial time (e.g. `metacode`
 *    requires `meta/avocado_dvsc_tester` for Avocado runs); codimango itself enforces this,
 *    not Michel.
 *
 * Note: there is **no `n` field**. Codimango has no `--n-concurrent` flag — it runs trials
 * sequentially within one invocation. For parallelism, queue multiple commands.
 */
class CodimangoCommandParser(
    private val allowedAgents: Set<String> = CodimangoEvents.ALLOWED_AGENTS,
    private val allowedEnvironmentTypes: Set<String> = CodimangoEvents.ALLOWED_ENVIRONMENT_TYPES,
    private val maxK: Int = CodimangoEvents.MAX_K,
) {

    fun parse(raw: JsonObject): ParseResult<CodimangoInvocation> {
        val rootStr = raw.str(CodimangoEvents.FIELD_ROOT)
            ?: return ParseResult.Invalid(
                "missing '${CodimangoEvents.FIELD_ROOT}' (absolute path to the project root where codimango runs)",
            )
        val root = File(rootStr)
        if (!root.isDirectory) {
            return ParseResult.Invalid("${CodimangoEvents.FIELD_ROOT} not a directory: $rootStr")
        }

        val task = raw.str(CodimangoEvents.FIELD_TASK)
            ?: return ParseResult.Invalid("missing '${CodimangoEvents.FIELD_TASK}'")
        if (!File(root, task).isDirectory) {
            return ParseResult.Invalid("${CodimangoEvents.FIELD_TASK} folder does not exist under root: $task")
        }

        val agent = raw.str(CodimangoEvents.FIELD_AGENT) ?: CodimangoEvents.DEFAULT_AGENT
        if (agent !in allowedAgents) {
            return ParseResult.Invalid(
                "${CodimangoEvents.FIELD_AGENT} must be one of $allowedAgents, was '$agent'",
            )
        }

        val k = raw.intOrDefault(CodimangoEvents.FIELD_K, CodimangoEvents.DEFAULT_K)
        if (k !in 1..maxK) return ParseResult.Invalid("${CodimangoEvents.FIELD_K} must be 1..$maxK")

        val environmentType = raw.str(CodimangoEvents.FIELD_ENVIRONMENT_TYPE)
            ?: CodimangoEvents.DEFAULT_ENVIRONMENT_TYPE
        if (environmentType !in allowedEnvironmentTypes) {
            return ParseResult.Invalid(
                "${CodimangoEvents.FIELD_ENVIRONMENT_TYPE} must be one of $allowedEnvironmentTypes, was '$environmentType'",
            )
        }

        val model = raw.str(CodimangoEvents.FIELD_MODEL)
        val forceRebuild = raw.boolOrDefault(CodimangoEvents.FIELD_FORCE_REBUILD, false)
        val verbose = raw.boolOrDefault(CodimangoEvents.FIELD_VERBOSE, false)
        val metacodeVersion = raw.str(CodimangoEvents.FIELD_METACODE_VERSION)
        val agentKwargs = parseStringMap(raw.obj(CodimangoEvents.FIELD_AGENT_KWARGS))
        val env = parseStringMap(raw.obj(CodimangoEvents.FIELD_ENV))
        val envPassthrough = parseStringList(raw[CodimangoEvents.FIELD_ENV_PASSTHROUGH] as? JsonArray)
        val mounts = parseStringList(raw[CodimangoEvents.FIELD_MOUNTS] as? JsonArray)

        return ParseResult.Valid(
            CodimangoInvocation(
                root = root.canonicalFile,
                task = task,
                agent = agent,
                model = model,
                k = k,
                forceRebuild = forceRebuild,
                verbose = verbose,
                metacodeVersion = metacodeVersion,
                environmentType = environmentType,
                agentKwargs = agentKwargs,
                env = env,
                envPassthrough = envPassthrough,
                mounts = mounts,
            ),
        )
    }

    private fun parseStringMap(obj: JsonObject?): Map<String, String> =
        obj?.entries?.mapNotNull { (key, value) ->
            (value as? JsonPrimitive)?.let { key to it.content }
        }?.toMap()
            ?: emptyMap()

    private fun parseStringList(arr: JsonArray?): List<String> =
        arr?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList()
}

/**
 * Builds the argv passed to the codimango CLI from a parsed [CodimangoInvocation].
 *
 * Codimango has no `--config` file equivalent — flags are passed directly. `force_rebuild`
 * maps to `-f`; `verbose` to `-v`; `metacode_version` to `--metacode-version`.
 *
 * `k` is always emitted explicitly (even at the default 1) so the spawned argv is
 * self-documenting and matches what users would type by hand.
 *
 * Env vars from [CodimangoInvocation.envPassthrough] are resolved from the host process env
 * at build time via [envResolver]. Pass `redacted = true` when building argv for logging —
 * passthrough values become `<redacted>` so secrets don't leak into event payloads.
 */
class CodimangoArgvBuilder(
    private val envResolver: (String) -> String? = System::getenv,
) {

    /** Result of [build]: the argv list plus any errors that arose resolving passthrough env. */
    data class Result(val argv: List<String>, val missingEnv: List<String>)

    fun build(invocation: CodimangoInvocation, redacted: Boolean = false): Result {
        val argv = mutableListOf(
            "codimango", "bench", "run",
            "-p", invocation.task,
            "-a", invocation.agent,
            "-k", invocation.k.toString(),
            "--environment-type", invocation.environmentType,
        )
        invocation.model?.let { argv += listOf("-m", it) }
        invocation.metacodeVersion?.let { argv += listOf("--metacode-version", it) }
        if (invocation.forceRebuild) argv += "-f"
        if (invocation.verbose) argv += "-v"
        for ((key, value) in invocation.agentKwargs) {
            argv += listOf("--agent-kwarg", "$key=$value")
        }
        for ((key, value) in invocation.env) {
            argv += listOf("-e", "$key=$value")
        }
        val missing = mutableListOf<String>()
        // Implicit passthrough: silently forward canonical Avocado auth vars if their host
        // source is set. The map indirection lets us rename (e.g. metacode-in-container reads
        // LLAMA_API_KEY but we source the value from the host's OPENAI_API_KEY).
        // De-dupe against explicit env_passthrough so the same container var isn't emitted twice.
        val explicitNames = invocation.envPassthrough.toSet()
        for ((containerName, hostName) in CodimangoEvents.IMPLICIT_PASSTHROUGH) {
            if (containerName in explicitNames) continue
            val value = if (redacted) {
                // Only redact if the source actually exists — otherwise skip entirely.
                if (envResolver(hostName) == null) continue else CodimangoEvents.REDACTED
            } else {
                envResolver(hostName) ?: continue
            }
            argv += listOf("-e", "$containerName=$value")
        }
        for (name in invocation.envPassthrough) {
            if (redacted) {
                argv += listOf("-e", "$name=${CodimangoEvents.REDACTED}")
                continue
            }
            val value = envResolver(name)
            if (value == null) {
                missing += name
                continue
            }
            argv += listOf("-e", "$name=$value")
        }
        for (mount in invocation.mounts) {
            argv += listOf("--mount", mount)
        }
        return Result(argv = argv, missingEnv = missing)
    }
}
