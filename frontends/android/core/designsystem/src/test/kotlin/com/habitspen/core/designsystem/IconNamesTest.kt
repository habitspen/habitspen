package com.habitspen.core.designsystem

import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIconCache
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.icons.automaticHabitIcon
import com.habitspen.core.designsystem.icons.data.habitIconSets
import com.habitspen.core.designsystem.icons.data.routineIconEntries
import com.habitspen.core.designsystem.icons.resolveHabitIcon
import com.habitspen.core.designsystem.icons.resolveRoutineIconName
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.IconSet
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.testing.SharedFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import kotlin.test.Test

/**
 * Verifies icon sets, names, labels, picker order, and automatic fallbacks against
 * `shared/habit-icons.json` and `:core:model` (SH-09, `stage-b.md §4 #3-#5`).
 */
public class IconNamesTest {

    private val sharedJson = Json.parseToJsonElement(SharedFiles.readSharedText("habit-icons.json")).jsonObject

    @Test
    public fun `habit icon groups, names, labels, and order match shared habit-icons json`() {
        val jsonGroups = sharedJson.getValue("habit_groups").jsonArray
        assertEquals(jsonGroups.size, habitIconSets.size)
        assertEquals(IconSet.entries.size, habitIconSets.size)

        jsonGroups.forEachIndexed { idx, element ->
            val obj = element.jsonObject
            val expectedName = obj.getValue("name").jsonPrimitive.content
            val actualGroup = habitIconSets[idx]
            assertEquals(expectedName, actualGroup.name)
            assertEquals(IconSet.entries[idx], actualGroup.set)
            assertEquals(expectedName, actualGroup.set.wireName)

            val jsonIcons = obj.getValue("icons").jsonArray
            assertEquals(jsonIcons.size, actualGroup.entries.size)
            assertEquals(actualGroup.set.icons, actualGroup.entries.map { it.key })

            jsonIcons.forEachIndexed { iconIdx, iconElement ->
                val iconObj = iconElement.jsonObject
                val wire = iconObj.getValue("name").jsonPrimitive.content
                val label = iconObj.getValue("label").jsonPrimitive.content
                val entry = actualGroup.entries[iconIdx]
                assertEquals(IconKey(wire), entry.key)
                assertEquals(wire, entry.icon.wire)
                assertEquals(label, entry.displayName)
                assertTrue(HpIconCache.rawSpecsFor(entry.icon).isNotEmpty(), "Missing drawing for $wire")
            }
        }
    }

    @Test
    public fun `routine icons, labels, and order match shared habit-icons json`() {
        val jsonRoutines = sharedJson.getValue("routine_icons").jsonArray
        assertEquals(jsonRoutines.size, routineIconEntries.size)
        assertEquals(IconKey.ROUTINE_ICONS, routineIconEntries.map { it.key })

        jsonRoutines.forEachIndexed { idx, element ->
            val obj = element.jsonObject
            val wire = obj.getValue("name").jsonPrimitive.content
            val label = obj.getValue("label").jsonPrimitive.content
            val entry = routineIconEntries[idx]
            assertEquals(IconKey(wire), entry.key)
            assertEquals(wire, entry.icon.wire)
            assertEquals(label, entry.displayName)
            assertTrue(HpIconCache.rawSpecsFor(entry.icon).isNotEmpty(), "Missing drawing for $wire")
            assertEquals(entry.icon, resolveRoutineIconName(entry.key))
        }
        assertEquals(HpUiIcons.CLOCK, resolveRoutineIconName(IconKey("future_routine_icon")))
    }

    @Test
    public fun `every model icon key and HpIconName has a drawing and unknown falls back to automatic`() {
        for (key in IconKey.HABIT_ICONS + IconKey.ROUTINE_ICONS) {
            val icon = checkNotNull(HpIconName.fromWire(key.wire)) { "Missing HpIconName for ${key.wire}" }
            assertTrue(HpIconCache.rawSpecsFor(icon).isNotEmpty())
        }
        for (name in HpIconName.entries) {
            assertTrue(HpIconCache.rawSpecsFor(name).isNotEmpty(), "Empty parts for ${name.wire}")
        }

        // Automatic habit icon matches Flutter's hpHabitIcon rules.
        assertEquals(HpHabitIcons.SUN, automaticHabitIcon(kind = HabitKind.PERCENT, color = ColorKey.YELLOW))
        assertEquals(HpHabitIcons.BOOK, automaticHabitIcon(kind = HabitKind.PERCENT, color = ColorKey.BLUE))
        assertEquals(HpHabitIcons.PHONE, automaticHabitIcon(kind = HabitKind.AVOID, color = ColorKey.RED))
        assertEquals(HpHabitIcons.PHONE, automaticHabitIcon(kind = HabitKind.AVOID, color = ColorKey.MAGENTA))
        assertEquals(HpHabitIcons.SHIELD, automaticHabitIcon(kind = HabitKind.AVOID, color = ColorKey.GREEN))
        assertEquals(HpHabitIcons.RUN, automaticHabitIcon(kind = HabitKind.CHECK, color = ColorKey.ORANGE))
        assertEquals(HpHabitIcons.WATER, automaticHabitIcon(kind = HabitKind.CHECK, color = ColorKey.AQUA))
        assertEquals(HpHabitIcons.FLAME, automaticHabitIcon(kind = HabitKind.CHECK, color = ColorKey.RED))
        assertEquals(HpHabitIcons.LEAF, automaticHabitIcon(kind = HabitKind.CHECK, color = ColorKey.GRAY))

        // Unknown future icon name draws as automatic while keeping the stored IconKey intact.
        val unknown = IconKey("rocket_from_future_version")
        for (palette in PaletteColor.entries) {
            val key = ColorKey.fromWire(palette.wire)
            assertEquals(
                automaticHabitIcon(kind = HabitKind.CHECK, color = key),
                resolveHabitIcon(icon = unknown, kind = HabitKind.CHECK, color = key),
            )
        }
        assertEquals(
            HpHabitIcons.HEART,
            resolveHabitIcon(icon = IconKey("heart"), kind = HabitKind.CHECK, color = ColorKey.BLUE),
        )
    }
}
