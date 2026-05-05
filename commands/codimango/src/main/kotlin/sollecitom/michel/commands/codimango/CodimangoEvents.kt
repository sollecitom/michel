package sollecitom.michel.commands.codimango

internal object CodimangoEvents {
    const val NAMESPACE = "codimango"
    const val TYPE = "$NAMESPACE/run"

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
    const val FIELD_ENV_PASSTHROUGH = "env_passthrough"
    const val FIELD_MOUNTS = "mounts"

    const val REDACTED = "<redacted>"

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

    /**
     * Env vars Michel always forwards into the container if their source is set in the host
     * process env, without needing to be listed in the payload's [FIELD_ENV_PASSTHROUGH].
     *
     * Map shape: `<container var name>` -> `<host env var to read the value from>`. This
     * indirection lets us rename — e.g. metacode-in-container reads `LLAMA_API_KEY` (per the
     * workplace fix `-e LLAMA_API_KEY=$OPENAI_API_KEY`), but we want to source the value from
     * the host's standard `OPENAI_API_KEY`.
     *
     * Defaults are the canonical Avocado auth set:
     *  - `OPENAI_API_KEY`   <- `OPENAI_API_KEY`  (for any agent that reads the original name)
     *  - `LLAMA_API_KEY`    <- `OPENAI_API_KEY`  (for metacode-in-container — the working fix)
     *  - `OPENAI_API_BASE`  <- `OPENAI_API_BASE` (so requests land on `api.llama.com/compat/v1/`)
     *
     * Harmless for non-metacode agents — they ignore unread vars. Missing host vars are
     * silently skipped (unlike explicit [FIELD_ENV_PASSTHROUGH], which errors).
     */
    val IMPLICIT_PASSTHROUGH: Map<String, String> = mapOf(
        "OPENAI_API_KEY" to "OPENAI_API_KEY",
        "LLAMA_API_KEY" to "OPENAI_API_KEY",
        "OPENAI_API_BASE" to "OPENAI_API_BASE",
    )
}
