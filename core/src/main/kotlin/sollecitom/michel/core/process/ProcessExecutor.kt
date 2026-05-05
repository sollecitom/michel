package sollecitom.michel.core.process

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Specification for spawning a child process.
 *
 * @property argv argv[0] is the executable; argv[1..] are arguments.
 * @property workingDir cwd for the child.
 * @property timeoutMs hard limit; the process is forcibly killed if it exceeds this.
 * @property tailLines how many trailing stdout/stderr lines to retain. Earlier output is
 *  silently dropped to keep memory bounded for chatty processes.
 * @property redirectErrorStream merge stderr into stdout (default true; common for build tools).
 * @property onPidAvailable invoked once after fork with the child's OS PID. Useful for emitting
 *  a `started` event before the process completes.
 */
data class ProcessSpec(
    val argv: List<String>,
    val workingDir: File,
    val timeoutMs: Long,
    val tailLines: Int = 200,
    val redirectErrorStream: Boolean = true,
    val onPidAvailable: (Long) -> Unit = {},
)

/**
 * Outcome of a [ProcessExecutor.execute].
 *
 * @property exitCode null iff [timedOut] is true (process was killed before exiting cleanly).
 */
data class ProcessOutcome(
    val exitCode: Int?,
    val timedOut: Boolean,
    val durationMs: Long,
    val tail: List<String>,
)

/**
 * Spawns a subprocess, captures the rolling tail of its merged stdout/stderr, enforces a hard
 * timeout. Used by all handlers that need to run external commands.
 *
 * The reader thread is a daemon, so a hung process won't prevent JVM shutdown. The tail is
 * captured under a lock that's also acquired on snapshot, so the result is consistent even if
 * the reader is mid-write at timeout.
 */
class ProcessExecutor(
    private val processRegistry: ProcessRegistry = ProcessRegistry(),
) {

    fun execute(spec: ProcessSpec): ProcessOutcome {
        val started = System.currentTimeMillis()
        val proc = ProcessBuilder(spec.argv)
            .directory(spec.workingDir)
            .redirectErrorStream(spec.redirectErrorStream)
            .start()
        processRegistry.register(proc)
        try {
            spec.onPidAvailable(proc.pid())

            val tail = ArrayDeque<String>()
            val readerThread = Thread {
                proc.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        synchronized(tail) {
                            tail.addLast(line)
                            while (tail.size > spec.tailLines) tail.removeFirst()
                        }
                    }
                }
            }.apply { isDaemon = true; start() }

            val finishedInTime = proc.waitFor(spec.timeoutMs, TimeUnit.MILLISECONDS)
            if (!finishedInTime) {
                proc.destroyForcibly()
                proc.waitFor(30, TimeUnit.SECONDS)
            }
            readerThread.join(5_000)

            val tailSnapshot = synchronized(tail) { tail.toList() }
            return ProcessOutcome(
                exitCode = if (finishedInTime) proc.exitValue() else null,
                timedOut = !finishedInTime,
                durationMs = System.currentTimeMillis() - started,
                tail = tailSnapshot,
            )
        } finally {
            processRegistry.unregister(proc)
        }
    }
}
