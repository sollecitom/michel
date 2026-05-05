package sollecitom.michel.commands.codimango

internal object CodimangoEvents {
    const val TYPE = "codimango"

    const val RUN_STARTING = "$TYPE.run_starting"
    const val RUN_STARTED = "$TYPE.run_started"
    const val RUN_PROGRESS = "$TYPE.run_progress"
    const val RUN_COMPLETED = "$TYPE.run_completed"
    const val ERROR = "$TYPE.error"
    const val WARN = "$TYPE.warn"

    const val FIELD_ROOT = "root"
    const val FIELD_TASK = "task"
    const val FIELD_AGENT = "agent"
    const val FIELD_MODEL = "model"
    const val FIELD_K = "k"
    const val FIELD_FORCE_REBUILD = "force_rebuild"
    const val FIELD_VERBOSE = "verbose"
    const val FIELD_METACODE_VERSION = "metacode_version"
    const val FIELD_ENVIRONMENT_TYPE = "environment_type"
    const val FIELD_AGENT_KWARGS = "agent_kwargs"
    const val FIELD_ENV = "env"
    const val FIELD_MOUNTS = "mounts"

    const val FIELD_PID = "pid"
    const val FIELD_RUN_DIR = "run_dir"
    const val FIELD_ARGV = "argv"
    const val FIELD_TRIALS_DONE = "trials_done"
    const val FIELD_TRIALS_TOTAL = "trials_total"
    const val FIELD_ELAPSED_SEC = "elapsed_sec"
    const val FIELD_DURATION_SEC = "duration_sec"
    const val FIELD_CODIMANGO_EXIT = "codimango_exit"

    const val DEFAULT_AGENT = "oracle"
    const val DEFAULT_ENVIRONMENT_TYPE = "docker"
    const val MAX_K = 20
    const val DEFAULT_K = 1

    const val DEFAULT_RUN_DIR_DETECT_TIMEOUT_MS = 300_000L
    const val DEFAULT_HARD_TIMEOUT_MS = 7_200_000L
    const val DEFAULT_TRIAL_POLL_INTERVAL_MS = 30_000L

    val ALLOWED_AGENTS: Set<String> = setOf("oracle", "claude-code", "codex", "opencode", "metacode")
    val ALLOWED_ENVIRONMENT_TYPES: Set<String> = setOf("docker", "daytona")
}
