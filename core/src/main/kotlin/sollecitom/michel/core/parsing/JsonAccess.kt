package sollecitom.michel.core.parsing

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Light extension functions for accessing typed fields out of a [JsonObject] without ceremony.
 * Used by handlers when parsing their command payloads — kept here so handler modules don't
 * each reinvent them.
 */

fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

fun JsonObject.intOrDefault(key: String, default: Int): Int = int(key) ?: default

fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

fun JsonObject.boolOrDefault(key: String, default: Boolean): Boolean = bool(key) ?: default

fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

/** Parse a JSON array of strings, dropping any non-string entries. */
fun JsonArray.toStringList(): List<String> = mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
