package sollecitom.michel.commands.codimango_cloud.common

import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import sollecitom.michel.core.EventEmitter

/**
 * Standard error event used across the codimango_cloud family. Includes the trailing process
 * tail when available so consumers don't have to crawl back through the output log.
 */
internal fun EventEmitter.emitCloudError(
    commandId: String,
    type: String,
    message: String,
    tail: List<String> = emptyList(),
) {
    emit(commandId, "$type.error") {
        put("error", message)
        if (tail.isNotEmpty()) {
            put(CodimangoCloudConstants.FIELD_TAIL, buildJsonArray { tail.takeLast(10).forEach { add(it) } })
        }
    }
}
