package sollecitom.michel.commands.gradle

/** Constants for the gradle command — payload field names, event names, defaults. */
internal object GradleEvents {
    const val NAMESPACE = "gradle"
    const val TYPE = "$NAMESPACE/run"

    const val STARTING = "$TYPE.starting"
    const val STARTED = "$TYPE.started"
    const val COMPLETED = "$TYPE.completed"
    const val ERROR = "$TYPE.error"

    const val FIELD_CWD = "cwd"
    const val FIELD_SUBFOLDER = "subfolder"
    const val FIELD_ARGS = "args"
    const val FIELD_GRADLEW = "gradlew"
    const val FIELD_TIMEOUT_SEC = "timeout_sec"
    const val FIELD_ARGV = "argv"

    const val DEFAULT_GRADLEW_NAME = "./gradlew"
    const val DEFAULT_TIMEOUT_SEC = 1800
    const val MAX_TIMEOUT_SEC = 7200
    const val DEFAULT_TAIL_LINES = 200
}
