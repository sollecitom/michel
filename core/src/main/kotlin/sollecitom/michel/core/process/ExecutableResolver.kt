package sollecitom.michel.core.process

import java.io.File

/**
 * Locates an executable by name. Used by handlers that need to invoke a binary that may live
 * anywhere on the user's PATH (`just`, `harbor`, `git`, etc.).
 *
 * Search order:
 *  1. If [name] contains a path separator, treat it as an absolute or relative path and check
 *     [File.canExecute] directly.
 *  2. Otherwise walk `$PATH`, then a fixed list of common locations (Homebrew, /usr/local, etc.)
 *     for the first hit that's executable.
 */
object ExecutableResolver {

    private val FALLBACK_PATHS = listOf(
        "/opt/homebrew/bin",
        "/usr/local/bin",
        "/usr/bin",
        "/bin",
    )

    fun resolve(name: String): File? {
        if (name.contains('/')) {
            return File(name).takeIf { it.canExecute() }
        }
        val pathDirs = System.getenv("PATH").orEmpty().split(":").filter { it.isNotEmpty() }
        return (pathDirs + FALLBACK_PATHS).asSequence()
            .map { File(it, name) }
            .firstOrNull { it.canExecute() }
    }
}
