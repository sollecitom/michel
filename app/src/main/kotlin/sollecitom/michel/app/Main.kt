package sollecitom.michel.app

import sollecitom.michel.commands.codimango.CodimangoCommandHandler
import sollecitom.michel.commands.gradle.GradleCommandHandler
import sollecitom.michel.commands.harbor.HarborCommandHandler
import sollecitom.michel.commands.just.JustCommandHandler
import sollecitom.michel.commands.noop.NoopCommandHandler
import sollecitom.michel.commands.shutdown.ShutdownCommandHandler
import sollecitom.michel.core.CommandRegistry
import sollecitom.michel.core.Cursor
import sollecitom.michel.core.InputReader
import sollecitom.michel.core.JsonlEventEmitter
import sollecitom.michel.core.Michel
import sollecitom.michel.core.process.ProcessExecutor
import java.io.File

/**
 * Entry point. Wires Michel together with the standard set of command handlers.
 *
 * To add or remove command types, edit the [CommandRegistry.Builder] block below — that's the
 * single allow-list. To add a brand new command type, create a new module under `commands/`,
 * add `include(":commands:<name>")` to `settings.gradle.kts`, add the dep to this module's
 * `build.gradle.kts`, then register the handler here.
 *
 * ## The model
 *
 * Michel is a stateless dispatcher. It has no notion of "current folder", "project root", or
 * any other implicit context. **Every command carries its own context in its payload** — gradle
 * commands carry `cwd`, harbor carries `root`, an HTTP-fetch handler would carry `url`, etc.
 * Different command types need different context fields; that's the handler's concern, not
 * Michel's.
 *
 * Michel itself only knows where to read/write its own state files.
 *
 * ## Configuration
 *
 * Single knob: `-Pmichel.workdir=<path>` (or via the wrapper script). On startup, Michel
 * creates `<workdir>/.michel_state/` containing three fixed-name files: `input`, `output`,
 * `cursor`. Default workdir: the directory Michel was launched from.
 */
fun main() {
    val config = MichelConfig.fromSystemProperties()
    config.stateDir.mkdirs()
    ensureExists(config.inputFile)
    ensureExists(config.outputFile)

    val emitter = JsonlEventEmitter(config.outputFile)
    val cursor = Cursor(config.cursorFile)
    val reader = InputReader(config.inputFile, cursor)

    // One shared ProcessExecutor across all process-spawning handlers (lightweight DI).
    val processExecutor = ProcessExecutor()

    val registry = CommandRegistry.Builder()
        .register(NoopCommandHandler())
        .register(ShutdownCommandHandler())
        .register(HarborCommandHandler())
        .register(CodimangoCommandHandler())
        .register(GradleCommandHandler(executor = processExecutor))
        .register(JustCommandHandler(executor = processExecutor))
        .build()

    System.err.println(
        "[michel] starting workdir=${config.workDir.absolutePath} state=${config.stateDir.absolutePath}",
    )
    Michel(reader, cursor, emitter, registry).run()
}

private fun ensureExists(file: File) {
    file.parentFile?.mkdirs()
    if (!file.exists()) file.createNewFile()
}
