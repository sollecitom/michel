package sollecitom.michel.commands.just

import kotlinx.serialization.json.JsonObject
import sollecitom.michel.core.ParseResult
import sollecitom.michel.core.parsing.array
import sollecitom.michel.core.parsing.intOrDefault
import sollecitom.michel.core.parsing.str
import sollecitom.michel.core.parsing.toStringList
import sollecitom.michel.core.process.ExecutableResolver
import sollecitom.michel.core.process.PathResolver
import java.io.File

/** Validated payload of a just command. Built by [JustCommandParser]. */
data class JustInvocation(
    val workingDir: File,
    val justBinary: File,
    val args: List<String>,
    val timeoutSec: Int,
) {
    val argv: List<String> get() = listOf(justBinary.absolutePath) + args
}

/**
 * Parses a just command's raw JSON into a [JustInvocation], or reports a [ParseResult.Invalid].
 *
 * @param executableResolver injectable so tests can stub out PATH lookup.
 */
class JustCommandParser(
    private val executableResolver: (String) -> File? = ExecutableResolver::resolve,
    private val maxTimeoutSec: Int = JustEvents.MAX_TIMEOUT_SEC,
    private val defaultTimeoutSec: Int = JustEvents.DEFAULT_TIMEOUT_SEC,
) {

    fun parse(raw: JsonObject): ParseResult<JustInvocation> {
        val cwd = raw.str(JustEvents.FIELD_CWD)
            ?: return ParseResult.Invalid("missing '${JustEvents.FIELD_CWD}' (absolute path to where just runs)")
        val workingDir = PathResolver.resolve(cwd, raw.str(JustEvents.FIELD_SUBFOLDER))
        if (!workingDir.isDirectory) {
            return ParseResult.Invalid("${JustEvents.FIELD_CWD} not a directory: ${workingDir.absolutePath}")
        }

        val args = raw.array(JustEvents.FIELD_ARGS)?.toStringList().orEmpty()
        if (args.isEmpty()) {
            return ParseResult.Invalid(
                "missing or empty '${JustEvents.FIELD_ARGS}' (JSON array of strings)",
            )
        }

        val binaryName = raw.str(JustEvents.FIELD_BINARY)?.takeIf { it.isNotBlank() }
            ?: JustEvents.DEFAULT_BINARY_NAME
        val justBinary = executableResolver(binaryName)
            ?: return ParseResult.Invalid("just binary not found on PATH or common locations: $binaryName")

        val timeoutSec = raw.intOrDefault(JustEvents.FIELD_TIMEOUT_SEC, defaultTimeoutSec)
            .coerceIn(1, maxTimeoutSec)

        return ParseResult.Valid(
            JustInvocation(
                workingDir = workingDir,
                justBinary = justBinary,
                args = args,
                timeoutSec = timeoutSec,
            ),
        )
    }
}
