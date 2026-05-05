package sollecitom.michel.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.TreeSet

/**
 * Tracks progress through the input log:
 *
 *  - **read cursor** — single global integer. The next line to read; advances when a line
 *    is parsed and dispatched. Read order is global because the input file is one stream.
 *  - **process cursors** — *one per namespace*. Each is the smallest line of that namespace
 *    that hasn't completed. Per-namespace, not global, because a long codimango trial
 *    blocking the global cursor would force replay of every fast noop/control/cancel that
 *    happened to be queued behind it (wasteful).
 *
 * On restart, the **replay set** is the union over all namespaces of:
 *   `{ line ∈ [namespace_cursor, read_cursor) | line.namespace == namespace }`
 *
 * which means each line gets replayed at most once, only if its own namespace's cursor
 * confirms it was unfinished. Fast-completing commands that interleaved with a long-running
 * one are NOT re-executed.
 *
 * **At-least-once semantics** — a line whose handler completed but whose `markCompleted`
 * call didn't flush the JSON file before a crash WILL replay. Handlers must be idempotent
 * or accept replay (codimango/harbor handlers create a new run dir each time, so replay is
 * non-destructive but wasteful — ~25 min per duplicate).
 *
 * **Migration from single-cursor:** if the legacy `cursor` file exists and the new state
 * file doesn't, both read_cursor and the special "global" namespace cursor are seeded from
 * it. After migration, all per-namespace cursors lazily start at 0.
 */
class ProgressTracker(
    private val readCursorFile: File,
    private val processCursorsFile: File,
    legacyCursorFile: File? = null,
) {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val readCursor = Cursor(readCursorFile)

    private val lock = Any()
    private val processCursors: MutableMap<String, Int> = mutableMapOf()
    private val completedAhead: MutableMap<String, TreeSet<Int>> = mutableMapOf()

    init {
        if (legacyCursorFile != null && legacyCursorFile.exists() &&
            !readCursorFile.exists() && !processCursorsFile.exists()) {
            val seed = legacyCursorFile.readText().trim().toIntOrNull() ?: 0
            readCursor.write(seed)
            // No per-namespace cursor seeding — they default to 0. Replay range will scan
            // the gap [0, read_cursor) once on first restart and identify per-namespace
            // anything that happens to be missing. (Effectively: legacy state replays
            // everything below the legacy cursor, which is wasteful for one boot but
            // self-corrects.)
        }
        loadProcessCursors()
    }

    /** Position the InputReader should read from next. */
    fun nextReadPosition(): Int = readCursor.read()

    /** Smallest unfinished line for [namespace]. Returns 0 if never written. */
    fun processedPosition(namespace: String): Int =
        synchronized(lock) { processCursors.getOrDefault(namespace, 0) }

    /** Snapshot of all per-namespace cursors. For diagnostics / events. */
    fun processedSnapshot(): Map<String, Int> =
        synchronized(lock) { processCursors.toMap() }

    /** Advance the read cursor past [lineNumber]. Called immediately after parsing a line. */
    fun advanceRead(lineNumber: Int) {
        readCursor.write(lineNumber + 1)
    }

    /**
     * Mark [lineNumber] as completed within [namespace]. May trigger one or more advances of
     * that namespace's cursor over its contiguous-completed prefix.
     *
     * Idempotent and thread-safe.
     */
    fun markCompleted(namespace: String, lineNumber: Int) {
        synchronized(lock) {
            val cur = processCursors.getOrDefault(namespace, 0)
            if (lineNumber < cur) return
            val ahead = completedAhead.getOrPut(namespace) { TreeSet() }
            ahead.add(lineNumber)
            var newCur = cur
            while (ahead.firstOrNull() == newCur) {
                ahead.pollFirst()
                newCur++
            }
            if (newCur != cur) {
                processCursors[namespace] = newCur
                persistProcessCursors()
            }
        }
    }

    /**
     * Lines that need to be replayed on startup. For each line in [0, read_cursor):
     *   - Parse its namespace from the raw JSON
     *   - If line >= namespace's process_cursor, include it
     *
     * [extractNamespace] is supplied by the caller so this class doesn't need to know
     * the wire format details (it gets a raw string per line).
     */
    fun computeReplayRange(
        rawLines: List<String>,
        extractNamespace: (rawLine: String) -> String?,
    ): List<Pair<Int, String>> {
        val readPos = nextReadPosition()
        val result = mutableListOf<Pair<Int, String>>()
        synchronized(lock) {
            for (lineNum in 0 until minOf(readPos, rawLines.size)) {
                val raw = rawLines[lineNum]
                if (raw.isBlank()) continue
                val namespace = extractNamespace(raw) ?: continue
                val cursor = processCursors.getOrDefault(namespace, 0)
                if (lineNum >= cursor) {
                    result.add(lineNum to raw)
                }
            }
        }
        return result
    }

    private fun persistProcessCursors() {
        val obj = buildJsonObject {
            for ((ns, cur) in processCursors.toSortedMap()) {
                put(ns, JsonPrimitive(cur))
            }
        }
        // Atomic via tmpfile + ATOMIC_MOVE — see Cursor.atomicWriteText. A SIGKILL during
        // this write leaves the previous JSON intact rather than a half-written corrupt
        // file that crashes the next startup parse.
        Cursor.atomicWriteText(
            processCursorsFile,
            json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), obj),
        )
    }

    private fun loadProcessCursors() {
        if (!processCursorsFile.exists()) return
        runCatching {
            val parsed = json.parseToJsonElement(processCursorsFile.readText()).jsonObject
            for ((ns, value) in parsed) {
                val cur = value.jsonPrimitive.intOrNull ?: continue
                processCursors[ns] = cur
            }
        }
    }
}
