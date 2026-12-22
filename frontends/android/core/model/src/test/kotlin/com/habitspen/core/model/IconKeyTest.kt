package com.habitspen.core.model

import com.habitspen.core.testing.SharedFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Verifies [IconSet] and [IconKey] match `shared/habit-icons.json` verbatim (03 §8).
 */
public class IconKeyTest {

    @Test
    public fun `IconSet and HABIT_ICONS match shared habit-icons json in exact order`() {
        val root = Json.parseToJsonElement(SharedFiles.readSharedText("habit-icons.json")).jsonObject
        val groups = root.getValue("habit_groups").jsonArray

        assertEquals(11, groups.size)
        assertEquals(groups.size, IconSet.entries.size)

        val expectedAll = mutableListOf<String>()
        groups.forEachIndexed { index, element ->
            val obj = element.jsonObject
            val groupName = obj.getValue("name").jsonPrimitive.content
            val icons = obj.getValue("icons").jsonArray.map { it.jsonObject.getValue("name").jsonPrimitive.content }
            val set = IconSet.entries[index]
            assertEquals(groupName, set.wireName)
            assertEquals(icons, set.icons.map { it.wire })
            expectedAll += icons
        }

        assertEquals(81, expectedAll.size)
        assertEquals(expectedAll, IconKey.HABIT_ICONS.map { it.wire })
    }

    @Test
    public fun `ROUTINE_ICONS matches shared habit-icons json in exact order`() {
        val root = Json.parseToJsonElement(SharedFiles.readSharedText("habit-icons.json")).jsonObject
        val routineIcons = root.getValue("routine_icons").jsonArray.map {
            it.jsonObject.getValue("name").jsonPrimitive.content
        }

        assertEquals(20, routineIcons.size)
        assertEquals(routineIcons, IconKey.ROUTINE_ICONS.map { it.wire })
    }

    @Test
    public fun `isHabitIcon, isRoutineIcon, and routineFromWire handle valid and unknown keys`() {
        assertTrue(IconKey("heart").isHabitIcon)
        assertTrue(IconKey("heart").isRoutineIcon)
        assertTrue(IconKey("water").isHabitIcon)
        assertFalse(IconKey("water").isRoutineIcon)
        assertFalse(IconKey("clock").isHabitIcon)
        assertTrue(IconKey("clock").isRoutineIcon)
        assertFalse(IconKey.AUTOMATIC.isHabitIcon)
        assertFalse(IconKey.AUTOMATIC.isRoutineIcon)

        assertEquals(IconKey("sunrise"), IconKey.routineFromWire("sunrise"))
        assertEquals(IconKey.AUTOMATIC, IconKey.routineFromWire("water"))
        assertEquals(IconKey.AUTOMATIC, IconKey.routineFromWire("unknown-icon"))
        assertEquals(IconKey.AUTOMATIC, IconKey.routineFromWire(""))
        assertEquals(IconKey.AUTOMATIC, IconKey.routineFromWire(null))
    }
}
