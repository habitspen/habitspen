package com.habitspen.core.designsystem

import com.habitspen.core.designsystem.icons.HpIconCache
import com.habitspen.core.designsystem.icons.HpIconMotion
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconPart
import com.habitspen.core.designsystem.icons.HpIconRole
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test

/**
 * Every icon's parts (path `d`, rect, circle, role, motion, motionIndex) are what the Flutter app
 * drew (SH-09, `stage-b.md §4 #3`). That app is gone; `flutter-answers/icons.json` keeps its
 * shapes. A new or changed icon is entered there too.
 */
public class IconShapesTest {

    private fun savedIcons(): JsonObject {
        val stream = checkNotNull(javaClass.getResourceAsStream("/flutter-answers/icons.json"))
        val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
        return Json.parseToJsonElement(text).jsonObject.getValue("icons").jsonObject
    }

    @Test
    public fun `every icon part matches Flutter hp_icons dart verbatim`() {
        val saved = savedIcons()
        assertEquals(saved.keys, HpIconName.entries.map { it.wire }.toSet())

        for (icon in HpIconName.entries) {
            val expected = saved.getValue(icon.wire).jsonArray.map { partOf(it.jsonObject) }
            assertEquals(expected, HpIconCache.rawSpecsFor(icon), "Shape mismatch for icon ${icon.wire}")
        }
    }

    private fun partOf(saved: JsonObject): HpIconPart {
        val role = saved["role"]?.let { HpIconRole.valueOf(it.jsonPrimitive.content) } ?: HpIconRole.STROKE
        val motion = saved["motion"]?.let { HpIconMotion.valueOf(it.jsonPrimitive.content) } ?: HpIconMotion.NONE
        val index = saved["motionIndex"]?.jsonPrimitive?.int ?: 0
        val n = saved["numbers"]?.jsonArray.orEmpty().map { it.jsonPrimitive.float }
        return when (val kind = saved.getValue("kind").jsonPrimitive.content) {
            "path" -> HpIconPart.Path(
                d = saved.getValue("d").jsonPrimitive.content,
                role = role,
                motion = motion,
                motionIndex = index,
            )

            "rect" -> HpIconPart.Rect(
                x = n[0],
                y = n[1],
                width = n[2],
                height = n[3],
                radius = n[4],
                role = role,
                motion = motion,
                motionIndex = index,
            )

            "circle" -> HpIconPart.Circle(
                cx = n[0],
                cy = n[1],
                radius = n[2],
                role = role,
                motion = motion,
                motionIndex = index,
            )

            else -> error("Unknown part kind $kind")
        }
    }
}
