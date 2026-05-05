package sollecitom.michel.commands.codimango_cloud.common

import sollecitom.michel.core.process.ProcessExecutor
import sollecitom.michel.core.process.ProcessSpec
import java.io.File

/** Result of a `codimango api ...` call. */
internal data class ApiResult(val exitCode: Int, val tail: List<String>) {
    val stdout: String get() = tail.joinToString("\n")
}

/**
 * Thin wrapper around the host's `codimango api ...` CLI. Every call goes through the shared
 * [ProcessExecutor] so it participates in Michel's process registry — CTRL+C / shutdown
 * cleanly aborts any in-flight call.
 */
internal class CodimangoApiClient(
    private val executor: ProcessExecutor,
    private val workingDir: File,
    private val timeoutMs: Long = CodimangoCloudConstants.SHORT_TIMEOUT_MS,
) {

    fun call(vararg args: String): ApiResult {
        val outcome = executor.execute(
            ProcessSpec(
                argv = listOf("codimango", "api") + args.toList(),
                workingDir = workingDir,
                timeoutMs = timeoutMs,
            ),
        )
        return ApiResult(exitCode = outcome.exitCode ?: -1, tail = outcome.tail)
    }
}
