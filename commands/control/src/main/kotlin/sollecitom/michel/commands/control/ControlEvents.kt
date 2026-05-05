package sollecitom.michel.commands.control

internal object ControlEvents {
    const val NAMESPACE = "control"
    const val TYPE_CANCEL = "$NAMESPACE/cancel"
    const val TYPE_LIST_INFLIGHT = "$NAMESPACE/list_inflight"

    const val FIELD_TARGET_ID = "target_id"
    const val FIELD_CANCELLED = "cancelled"
    const val FIELD_REASON = "reason"
    const val FIELD_INFLIGHT = "inflight"
    const val FIELD_TYPE = "type"
}
