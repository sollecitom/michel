package sollecitom.michel.commands.just

internal object JustEvents {
    const val NAMESPACE = "just"
    const val TYPE = "$NAMESPACE/run"

    const val STARTING = "$TYPE.starting"
    const val STARTED = "$TYPE.started"
    const val COMPLETED = "$TYPE.completed"
    const val ERROR = "$TYPE.error"

    const val FIELD_CWD = "cwd"
    const val FIELD_SUBFOLDER = "subfolder"
    const val FIELD_ARGS = "args"
    const val FIELD_BINARY = "just"
    const val FIELD_TIMEOUT_SEC = "timeout_sec"
    const val FIELD_ARGV = "argv"

    const val DEFAULT_BINARY_NAME = "just"
    const val DEFAULT_TIMEOUT_SEC = 1800
    const val MAX_TIMEOUT_SEC = 7200
    const val DEFAULT_TAIL_LINES = 200
}
