package sollecitom.michel.commands.codimango

internal object AiReviewEvents {
    const val TYPE = "${CodimangoEvents.NAMESPACE}/ai-review"

    const val FIELD_ROOT = "root"
    const val FIELD_TASK = "task"
    const val FIELD_SKILL = "skill"
    const val FIELD_TIMEOUT_SEC = "timeout_sec"
    const val FIELD_CWD = "cwd"
    const val FIELD_ARGV = "argv"

    const val DEFAULT_TIMEOUT_SEC = 600
    const val MAX_TIMEOUT_SEC = 3_600
    const val DEFAULT_TAIL_LINES = 400

    const val DEFAULT_SKILL_SWEBENCH = "review-task-swebench-v2"
    const val DEFAULT_SKILL_TBENCH = "review-task-tbench-v2"

    const val EVENT_NAMESPACE = TYPE
}
