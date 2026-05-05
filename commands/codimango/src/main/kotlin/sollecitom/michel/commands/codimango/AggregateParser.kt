package sollecitom.michel.commands.codimango

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import sollecitom.michel.core.parsing.intOrDefault
import sollecitom.michel.core.parsing.obj
import sollecitom.michel.core.parsing.str
import java.io.File

/**
 * Parses codimango's per-run output:
 *  - `<run_dir>/result.json`             — aggregate stats (n_trials, n_errors, evals, metrics)
 *  - `<run_dir>/<trial>/result.json`     — per-trial start/finish + exception info
 *  - `<run_dir>/<trial>/verifier/{reward.txt, verdict.json}` — pass/fail breakdown
 *  - `<run_dir>/<trial>/agent/`          — episode subdirs (counted)
 *
 * Surfaces all of this into a single payload appended to the `codimango.run_completed` event
 * so downstream consumers (LLM agents, dashboards) get a structured verdict without crawling
 * the filesystem themselves.
 *
 * Mirrors harbor's AggregateParser — both CLIs emit the same on-disk JSON schema.
 */
class AggregateParser {

    private val json = Json { ignoreUnknownKeys = true }

    /** Populate [builder] with `run_dir`, `n_trials`, `metrics`, `pass_at_k`, `trials[]`, etc. */
    fun appendTo(builder: JsonObjectBuilder, runDir: File, rootDir: File) {
        builder.put("run_dir", runDir.toRelativeString(rootDir))
        appendAggregate(builder, runDir)
        builder.put("trials", buildJsonArray { trialEntries(runDir).forEach { add(it) } })
    }

    private fun appendAggregate(builder: JsonObjectBuilder, runDir: File) {
        val aggregate = File(runDir, "result.json").takeIf { it.exists() } ?: return
        try {
            val parsed = json.parseToJsonElement(aggregate.readText()).jsonObject
            val stats = parsed.obj("stats")
            stats?.intOrDefault("n_trials", 0)?.let { builder.put("n_trials", it) }
            stats?.intOrDefault("n_errors", 0)?.let { builder.put("n_errors", it) }
            val evals = stats?.obj("evals")
            evals?.entries?.firstOrNull()?.let { (name, ev) ->
                builder.put("agent_eval", name)
                val obj = ev.jsonObject
                obj["metrics"]?.let { builder.put("metrics", it) }
                obj["pass_at_k"]?.let { builder.put("pass_at_k", it) }
                obj["reward_stats"]?.let { builder.put("reward_stats", it) }
                obj["exception_stats"]?.let { builder.put("exception_stats", it) }
            }
        } catch (e: Exception) {
            builder.put("aggregate_parse_error", e.message ?: e::class.simpleName ?: "unknown")
        }
    }

    private fun trialEntries(runDir: File): List<JsonObject> {
        val trialDirs = runDir.listFiles { f -> f.isDirectory && "__" in f.name }
            ?.sortedBy { it.name }
            ?: return emptyList()
        return trialDirs.map { trialDir ->
            buildJsonObject {
                put("trial", trialDir.name)
                appendVerdict(this, trialDir)
                appendEpisodes(this, trialDir)
                appendTrialResult(this, trialDir)
            }
        }
    }

    private fun appendVerdict(builder: JsonObjectBuilder, trialDir: File) {
        File(trialDir, "verifier/reward.txt").takeIf { it.exists() }?.let {
            builder.put("reward", it.readText().trim())
        }
        File(trialDir, "verifier/verdict.json").takeIf { it.exists() }?.let { vf ->
            try {
                val verdict = json.parseToJsonElement(vf.readText()).jsonObject
                verdict.obj("fail_to_pass")?.let {
                    builder.put("fail_to_pass_passed", it.values.count { v -> v.toString() == "\"passed\"" })
                    builder.put("fail_to_pass_total", it.size)
                }
                verdict.obj("pass_to_pass")?.let {
                    builder.put("pass_to_pass_passed", it.values.count { v -> v.toString() == "\"passed\"" })
                    builder.put("pass_to_pass_total", it.size)
                }
                verdict.intOrDefault("observed_count", 0).let {
                    builder.put("observed_count", it)
                }
            } catch (_: Exception) {
                // best-effort
            }
        }
    }

    private fun appendEpisodes(builder: JsonObjectBuilder, trialDir: File) {
        File(trialDir, "agent").takeIf { it.isDirectory }?.let { agentDir ->
            val count = agentDir.listFiles { f -> f.isDirectory && f.name.startsWith("episode") }?.size ?: 0
            builder.put("episodes", count)
        }
    }

    private fun appendTrialResult(builder: JsonObjectBuilder, trialDir: File) {
        File(trialDir, "result.json").takeIf { it.exists() }?.let { rf ->
            try {
                val obj = json.parseToJsonElement(rf.readText()).jsonObject
                obj.str("started_at")?.let { builder.put("started_at", it) }
                obj.str("finished_at")?.let { builder.put("finished_at", it) }
                obj.str("exception_class")?.let { builder.put("exception_class", it) }
            } catch (_: Exception) {
                // best-effort
            }
        }
    }
}
