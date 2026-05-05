package sollecitom.michel.core.process

import java.io.File

/**
 * Resolves a working-directory path that may be absolute or relative, with an optional
 * subfolder appended onto the result. Used by handlers that spawn subprocesses (gradle, just,
 * etc.) so cwd resolution behaves identically across them.
 *
 * Java's `File(parent, child)` blindly concatenates even when `child` is absolute, which
 * silently produces nonsense paths like `/base/abs/path`. This resolver fixes that by
 * detecting absolute paths explicitly.
 *
 * Relative paths are resolved against [baseForRelative] (default: the JVM's working directory
 * at startup). Each command should generally pass absolute paths to be self-contained;
 * [baseForRelative] is just a safety net.
 *
 * Examples (with `baseForRelative = /home/user/project`):
 *  - `resolve(".", null)`         → `/home/user/project`
 *  - `resolve("src", null)`       → `/home/user/project/src`
 *  - `resolve("/etc/foo", null)`  → `/etc/foo`
 *  - `resolve("src", "kotlin")`   → `/home/user/project/src/kotlin`
 *  - `resolve("/abs", "sub")`     → `/abs/sub`
 *  - `resolve("src", "/abs/sub")` → `/abs/sub`   (absolute subfolder wins)
 */
object PathResolver {

    fun resolve(
        path: String?,
        subfolder: String? = null,
        baseForRelative: File = File(System.getProperty("user.dir")),
    ): File {
        val first = path?.takeIf { it.isNotBlank() } ?: "."
        val resolvedBase = joinAbsoluteAware(baseForRelative, first)
        val sub = subfolder?.takeIf { it.isNotBlank() } ?: return resolvedBase.canonicalFile
        return joinAbsoluteAware(resolvedBase, sub).canonicalFile
    }

    private fun joinAbsoluteAware(base: File, child: String): File =
        if (child.startsWith("/")) File(child) else File(base, child)
}
