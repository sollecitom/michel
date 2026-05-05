package sollecitom.michel.commands.gradle

import kotlinx.serialization.json.JsonObject
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.parsing.array
import sollecitom.michel.core.parsing.intOrDefault
import sollecitom.michel.core.parsing.str
import sollecitom.michel.core.parsing.toStringList
import sollecitom.michel.core.process.PathResolver
import java.io.File

/** Validated payload of a gradle command. Built by [GradleCommandParser]. */
data class GradleInvocation(
    val workingDir: File,
    val gradlewBinary: File,
    val args: List<String>,
    val timeoutSec: Int,
) {
    val argv: List<String> get() = listOf(gradlewBinary.absolutePath) + args
}

/**
 * Parses a gradle command's raw JSON into a [GradleInvocation], or reports a [ParseResult.Invalid]
 * with a specific error. No I/O beyond `isDirectory` / `canExecute` checks; pure validation.
 */
class GradleCommandParser(
    private val maxTimeoutSec: Int = GradleEvents.MAX_TIMEOUT_SEC,
    private val defaultTimeoutSec: Int = GradleEvents.DEFAULT_TIMEOUT_SEC,
) {

    fun parse(raw: JsonObject): ParseResult<GradleInvocation> {
        val cwd = raw.str(GradleEvents.FIELD_CWD)
            ?: return ParseResult.Invalid("missing '${GradleEvents.FIELD_CWD}' (absolute path to where gradlew runs)")
        val workingDir = PathResolver.resolve(cwd, raw.str(GradleEvents.FIELD_SUBFOLDER))
        if (!workingDir.isDirectory) {
            return ParseResult.Invalid("${GradleEvents.FIELD_CWD} not a directory: ${workingDir.absolutePath}")
        }

        val args = raw.array(GradleEvents.FIELD_ARGS)?.toStringList().orEmpty()
        if (args.isEmpty()) {
            return ParseResult.Invalid(
                "missing or empty '${GradleEvents.FIELD_ARGS}' (JSON array of strings)",
            )
        }

        val gradlewName = raw.str(GradleEvents.FIELD_GRADLEW)?.takeIf { it.isNotBlank() }
            ?: GradleEvents.DEFAULT_GRADLEW_NAME
        val gradlewFile =
            if (gradlewName.startsWith("/")) File(gradlewName) else File(workingDir, gradlewName)
        if (!gradlewFile.canExecute()) {
            return ParseResult.Invalid("${GradleEvents.FIELD_GRADLEW} not executable: ${gradlewFile.absolutePath}")
        }

        val timeoutSec = raw.intOrDefault(GradleEvents.FIELD_TIMEOUT_SEC, defaultTimeoutSec)
            .coerceIn(1, maxTimeoutSec)

        return ParseResult.Valid(
            GradleInvocation(
                workingDir = workingDir,
                gradlewBinary = gradlewFile,
                args = args,
                timeoutSec = timeoutSec,
            ),
        )
    }
}
