package com.habitspen.core.importer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test
import kotlin.test.assertNull

/** Numbers written as text are read as today's app reads them (`tooling/flutter-answers`, 04b §5). */
public class DartNumTest {

    private fun cases(): List<JsonObject> {
        val stream = checkNotNull(javaClass.getResourceAsStream("/flutter-answers/dart-numbers.json"))
        val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
        return Json.parseToJsonElement(text).jsonObject.getValue("numbers").jsonArray.map { it.jsonObject }
    }

    private fun JsonObject.textOrNull(key: String): String? =
        getValue(key).takeUnless { it is JsonNull }?.jsonPrimitive?.content

    @Test
    public fun `every text is read, or not read, as Dart does`() {
        for (case in cases()) {
            val text = case.getValue("text").jsonPrimitive.content
            val expected = case.textOrNull("value")
            val read = DartNum.tryParse(text)
            if (expected == null) {
                assertNull(read, "'$text'")
            } else {
                assertEquals(expected.toDouble(), read, "'$text'")
            }
        }
    }

    @Test
    public fun `a half rounds away from zero as Dart rounds it`() {
        for (case in cases()) {
            val rounded = case.textOrNull("rounded") ?: continue
            val value = checkNotNull(DartNum.tryParse(case.getValue("text").jsonPrimitive.content))
            assertEquals(rounded.toDouble() + 0.0, DartNum.round(value) + 0.0, case.toString())
        }
    }
}
