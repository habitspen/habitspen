package com.habitspen.core.database

import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.normalizeSchedule
import com.habitspen.core.model.parseWireDay
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

private const val MIN_SCHEDULE_BITS = 1
private const val MAX_SCHEDULE_BITS = 127

/** A list of IDs or tags as its column holds it. */
public fun encodeStringListJson(values: List<String>): String = Json.encodeToString(
    JsonArray.serializer(),
    buildJsonArray {
        for (value in values) {
            add(JsonPrimitive(value))
        }
    },
)

/** Reads such a column. */
public fun decodeStringListJson(raw: String): List<String> {
    val parsed = parseJsonElementOrNull(raw) as? JsonArray ?: return emptyList()
    val out = ArrayList<String>(parsed.size)
    for (element in parsed) {
        val primitive = element as? JsonPrimitive ?: continue
        if (primitive.isString) {
            out.add(primitive.content)
        }
    }
    return out.toList()
}

/** A habit's days as their column holds them. */
public fun encodeScheduleJson(segments: List<ScheduleSegment>): String = Json.encodeToString(
    JsonArray.serializer(),
    buildJsonArray {
        for (segment in segments) {
            add(
                buildJsonObject {
                    put(key = "start", value = segment.start.toString())
                    put(key = "weekdays", value = segment.weekdays.bits)
                },
            )
        }
    },
)

/** Reads such a column. */
public fun decodeScheduleJson(raw: String): List<ScheduleSegment> {
    val parsed = parseJsonElementOrNull(raw) as? JsonArray ?: return emptyList()
    val out = ArrayList<ScheduleSegment>(parsed.size)
    for (element in parsed) {
        parseScheduleSegment(element)?.let(out::add)
    }
    return normalizeSchedule(out)
}

private fun parseScheduleSegment(element: kotlinx.serialization.json.JsonElement): ScheduleSegment? {
    val obj = element as? JsonObject ?: return null
    val startRaw = (obj["start"] as? JsonPrimitive)?.takeIf { it.isString }?.content
    val start = parseWireDay(startRaw) ?: return null
    val bits = (obj["weekdays"] as? JsonPrimitive)?.intOrNull ?: return null
    return if (bits in MIN_SCHEDULE_BITS..MAX_SCHEDULE_BITS) {
        ScheduleSegment(start = start, weekdays = WeekdayMask(bits))
    } else {
        null
    }
}

private fun parseJsonElementOrNull(raw: String) = try {
    Json.parseToJsonElement(raw)
} catch (_: SerializationException) {
    null
} catch (_: IllegalArgumentException) {
    null
}
