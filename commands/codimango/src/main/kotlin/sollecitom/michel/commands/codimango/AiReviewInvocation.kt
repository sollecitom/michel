package sollecitom.michel.commands.codimango

import kotlinx.serialization.json.JsonObject
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.parsing.intOrDefault
import sollecitom.michel.core.parsing.str
import sollecitom.michel.core.process.ExecutableResolver
import java.io.File

/** Validated payload for `codimango/ai-review`. */
data class AiReviewInvocation(
    val codimangoBinary: File,
    val workingDir: File,
    val skill: String,
    val task: String,
    val timeoutSec: Int,
) {
    val argv: List<String> get() = listOf(
        codimangoBinary.absolutePath,
        "bench",
        "ai-review",
        skill,
        "-p",
        task,
    )
}

/**
 * Parses the JSON payload for `codimango/ai-review`.
 *
 * Required fields:
 *  - `root`     — absolute path to the directory whose direct children are task folders
 *                 (e.g. `~/AAI/workspace/tasks/swebench`).
 *  - `task`     — folder name of the task to review (relative to `root`).
 *  - `skill`    — review skill name (e.g. `review-task-swebench-v2`).
 *
 * Optional:
 *  - `timeout_sec` — hard kill if exceeded (default 600, max 3600).
 */
class AiReviewCommandParser(
    private val executableResolver: (String) -> File? = ExecutableResolver::resolve,
    private val maxTimeoutSec: Int = AiReviewEvents.MAX_TIMEOUT_SEC,
    private val defaultTimeoutSec: Int = AiReviewEvents.DEFAULT_TIMEOUT_SEC,
) {

    fun parse(raw: JsonObject): ParseResult<AiReviewInvocation> {
        val root = raw.str(AiReviewEvents.FIELD_ROOT)
            ?: return ParseResult.Invalid("missing '${AiReviewEvents.FIELD_ROOT}' (absolute path containing the task folder)")
        val workingDir = File(root)
        if (!workingDir.isDirectory) {
            return ParseResult.Invalid("${AiReviewEvents.FIELD_ROOT} not a directory: ${workingDir.absolutePath}")
        }
        val task = raw.str(AiReviewEvents.FIELD_TASK)
            ?: return ParseResult.Invalid("missing '${AiReviewEvents.FIELD_TASK}' (task folder name relative to root)")
        if (!File(workingDir, task).isDirectory) {
            return ParseResult.Invalid("task folder not found under root: ${File(workingDir, task).absolutePath}")
        }
        val skill = raw.str(AiReviewEvents.FIELD_SKILL)
            ?: return ParseResult.Invalid("missing '${AiReviewEvents.FIELD_SKILL}' (e.g. ${AiReviewEvents.DEFAULT_SKILL_SWEBENCH})")
        val timeoutSec = raw.intOrDefault(AiReviewEvents.FIELD_TIMEOUT_SEC, defaultTimeoutSec)
        if (timeoutSec <= 0 || timeoutSec > maxTimeoutSec) {
            return ParseResult.Invalid("${AiReviewEvents.FIELD_TIMEOUT_SEC} must be 1..$maxTimeoutSec, got $timeoutSec")
        }
        val codimango = executableResolver("codimango")
            ?: return ParseResult.Invalid("'codimango' not on PATH")
        return ParseResult.Valid(
            AiReviewInvocation(
                codimangoBinary = codimango,
                workingDir = workingDir,
                skill = skill,
                task = task,
                timeoutSec = timeoutSec,
            ),
        )
    }
}
