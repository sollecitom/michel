package sollecitom.michel.commands.codimango_cloud.common

/**
 * Constants shared across the codimango_cloud command family. Type strings follow
 * `codimango_cloud/<operation>` — the `/` is convention only; the registry doesn't parse it.
 */
internal object CodimangoCloudConstants {
    const val NAMESPACE = "codimango_cloud"

    const val TYPE_CREATE_TASK = "$NAMESPACE/create_task"
    const val TYPE_PUSH = "$NAMESPACE/push"
    const val TYPE_WATCH = "$NAMESPACE/watch"
    const val TYPE_VERDICT = "$NAMESPACE/verdict"
    const val TYPE_RUN = "$NAMESPACE/run"

    // Common payload fields
    const val FIELD_TASK = "task"
    const val FIELD_ROOT = "root"
    const val FIELD_TASK_URL = "task_url"
    const val FIELD_MESSAGE = "message"
    const val FIELD_ACTION = "action"
    const val FIELD_AFTER = "after"
    const val FIELD_ELAPSED_SEC = "elapsed_sec"
    const val FIELD_TAIL = "tail"

    // Push-specific
    const val FIELD_KICK_WITH_EMPTY_COMMIT = "kick_with_empty_commit"
    const val FIELD_GIT_REMOTE = "git_remote"
    const val FIELD_GIT_BRANCH = "git_branch"
    const val DEFAULT_KICK_WITH_EMPTY_COMMIT = false
    const val DEFAULT_GIT_REMOTE = "origin"
    const val DEFAULT_GIT_BRANCH = "main"

    // Watch-specific
    const val FIELD_WATCH_TIMEOUT_MIN = "watch_timeout_min"
    const val FIELD_POLL_INTERVAL_SEC = "poll_interval_sec"
    const val FIELD_VALIDATION = "validation"
    const val DEFAULT_WATCH_TIMEOUT_MIN = 60
    const val MAX_WATCH_TIMEOUT_MIN = 240
    const val DEFAULT_POLL_INTERVAL_SEC = 30L
    val TERMINAL_VALIDATION_STATES: Set<String> =
        setOf("passing", "failing", "blocked", "skipped", "errored")

    // Verdict-specific
    const val FIELD_FETCH_FAILURE_ANALYSES = "fetch_failure_analyses"
    const val FIELD_ORACLE = "oracle"
    const val FIELD_AGENT_RESULTS = "agent_results"
    const val FIELD_FAILURES = "failures"
    const val FIELD_TRIALS = "trials"
    const val FIELD_ANALYSIS = "analysis"
    const val DEFAULT_FETCH_FAILURE_ANALYSES = true

    // Process timeouts
    const val SHORT_TIMEOUT_MS = 30_000L
    const val GIT_TIMEOUT_MS = 120_000L

    /** Codimango exit code reserved for "not found" — see codimango skill. */
    const val EXIT_NOT_FOUND = 4

    const val TASK_URL_BASE = "https://www.codimango.com/admin/aai-hackathons/tasks"
    const val ADD_TASK_URL = "https://www.codimango.com/admin/aai-hackathons"
}
