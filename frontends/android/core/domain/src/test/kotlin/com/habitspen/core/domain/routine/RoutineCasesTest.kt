package com.habitspen.core.domain.routine

import com.habitspen.core.domain.scoring.DayItem
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.parseWireTime
import com.habitspen.core.testing.SharedFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test

/**
 * Validates all 9 timeline cases and 11 Current cases in `shared/routine-cases.json` plus Flutter's
 * `routine_test.dart` checks (SH-18, 03b §3, §5).
 */
public class RoutineCasesTest {

    private val fixture: JsonObject =
        Json.parseToJsonElement(SharedFiles.readSharedText("routine-cases.json")).jsonObject

    @TestFactory
    public fun `all shared timeline cases match Flutter and web`(): List<DynamicTest> {
        val defaultCollections = fixture.getValue("collections").jsonArray
        val habits = parseHabits(fixture.getValue("habits").jsonArray)
        val cases = fixture.getValue("cases").jsonArray
        assertEquals(EXPECTED_TIMELINE_CASES, cases.size)

        val seenNames = HashSet<String>(cases.size)
        return cases.map { element ->
            val obj = element.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            assertTrue(seenNames.add(name), "Duplicate timeline case name: $name")
            dynamicTest("timeline: $name") {
                verifyTimelineCase(obj = obj, habits = habits, defaultCollections = defaultCollections)
            }
        }
    }

    private fun parseHabits(array: JsonArray): List<Habit> = array.map { element ->
        val obj = element.jsonObject
        val id = obj.getValue("id").jsonPrimitive.content
        val collectionId = obj["collection"].stringOrNull()
        Habit(
            id = HabitId(id),
            name = id,
            kind = HabitKind.fromWire(obj.getValue("kind").jsonPrimitive.content),
            startDate = TEST_DAY,
            schedule = listOf(ScheduleSegment(TEST_DAY, WeekdayMask.EVERY_DAY)),
            routineIds = if (collectionId == null) emptyList() else listOf(RoutineId(collectionId)),
        )
    }

    private fun verifyTimelineCase(obj: JsonObject, habits: List<Habit>, defaultCollections: JsonArray) {
        val logged = obj.getValue("logged").jsonObject.mapValues { (_, v) -> v.jsonPrimitive.int }
        val items = habits.map { habit ->
            DayItem(habit = habit, value = logged[habit.id.value], hasNote = false)
        }
        val routines = parseRoutines(obj["collections"]?.jsonArray ?: defaultCollections)
        val minute = obj["minute"].intOrNull()
        val actual = routineTimeline(items = items, routines = routines, minute = minute)
        val expected = obj.getValue("expect").jsonArray.map { exp ->
            val expObj = exp.jsonObject
            ExpectedStop(
                stop = expObj["stop"].stringOrNull(),
                mark = expObj.getValue("mark").jsonPrimitive.content,
                featured = expObj.getValue("featured").jsonPrimitive.boolean,
                passed = expObj.getValue("passed").jsonPrimitive.boolean,
                finished = expObj.getValue("finished").jsonPrimitive.int,
                total = expObj.getValue("total").jsonPrimitive.int,
            )
        }
        assertEquals(
            expected,
            actual.map { stop ->
                ExpectedStop(
                    stop = stop.routine?.id?.value,
                    mark = stop.mark.name.lowercase(),
                    featured = stop.featured,
                    passed = stop.passed,
                    finished = stop.finished,
                    total = stop.total,
                )
            },
        )
        for (stop in actual) {
            assertEquals(stop.total - stop.finished, stop.left)
            assertEquals(stop.left == 0, stop.complete)
        }
    }

    @TestFactory
    public fun `all shared Current routine cases match Flutter and web`(): List<DynamicTest> {
        val cards = fixture.getValue("current_collections").jsonArray.map { element ->
            val obj = element.jsonObject
            val id = obj.getValue("id").jsonPrimitive.content
            Routine(
                id = RoutineId(id),
                name = id,
                time = RoutineTime.fromWire(
                    start = obj["start_time"].stringOrNull(),
                    end = obj["end_time"].stringOrNull(),
                ),
            )
        }
        val cases = fixture.getValue("current_cases").jsonArray
        assertEquals(EXPECTED_CURRENT_CASES, cases.size)

        val seenNames = HashSet<String>(cases.size)
        return cases.map { element ->
            val obj = element.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            assertTrue(seenNames.add(name), "Duplicate current case name: $name")
            dynamicTest("current: $name") {
                val minute = obj.getValue("minute").jsonPrimitive.int
                val due = obj.getValue("due").jsonArray
                    .map { RoutineId(it.jsonPrimitive.content) }
                    .toSet()
                val expectedId = obj["expect"].stringOrNull()
                val index = currentRoutineIndex(routines = cards, minute = minute, due = due)
                assertEquals(expectedId, index?.let { cards[it].id.value })
            }
        }
    }

    @Test
    public fun `inDayOrder lists timed routines by time keeping ties, then untimed routines`() {
        val routines = parseRoutines(fixture.getValue("collections").jsonArray)
        assertEquals(
            listOf("fajr", "empty", "zohr", "asr", "maghrib", "isha", "anytime", "learning"),
            inDayOrder(routines).map { it.id.value },
        )

        val tied = listOf(
            Routine(id = RoutineId("first"), name = "First", time = RoutineTime(LocalTime.of(8, 0))),
            Routine(id = RoutineId("second"), name = "Second", time = RoutineTime(LocalTime.of(8, 0))),
        )
        assertEquals(listOf("first", "second"), inDayOrder(tied).map { it.id.value })
    }

    @Test
    public fun `freeColor picks the first unused colour, then falls back to gray accent`() {
        fun routineWith(color: ColorKey): Routine = Routine(
            id = RoutineId(color.wire),
            name = color.wire,
            color = color,
        )

        val palette = listOf(
            ColorKey.BLUE,
            ColorKey.ORANGE,
            ColorKey.AQUA,
            ColorKey.YELLOW,
            ColorKey.MAGENTA,
            ColorKey.GREEN,
            ColorKey.VIOLET,
            ColorKey.RED,
        )
        assertEquals(ColorKey.BLUE, freeColor(emptyList(), palette))
        assertEquals(
            ColorKey.ORANGE,
            freeColor(listOf(routineWith(ColorKey.BLUE), routineWith(ColorKey.GRAY)), palette),
        )
        assertEquals(ColorKey.GRAY, freeColor(palette.map(::routineWith), palette))
    }

    @Test
    public fun `routineDurationMinutes computes spans including overnight wraps and omits unset or equal`() {
        assertNull(routineDurationMinutes(null))
        assertNull(routineDurationMinutes(RoutineTime(start = LocalTime.of(7, 0), end = null)))
        assertNull(routineDurationMinutes(RoutineTime(start = LocalTime.of(7, 0), end = LocalTime.of(7, 0))))
        assertEquals(
            240,
            routineDurationMinutes(RoutineTime(start = LocalTime.of(13, 0), end = LocalTime.of(17, 0))),
        )
        assertEquals(
            90,
            routineDurationMinutes(RoutineTime(start = LocalTime.of(7, 0), end = LocalTime.of(8, 30))),
        )
        assertEquals(
            45,
            routineDurationMinutes(RoutineTime(start = LocalTime.of(22, 30), end = LocalTime.of(23, 15))),
        )
        assertEquals(
            150,
            routineDurationMinutes(RoutineTime(start = LocalTime.of(22, 30), end = LocalTime.of(1, 0))),
        )
    }

    @Test
    public fun `autoRoutineIcon and resolveRoutineIcon pick time-of-day icon unless explicit routine icon is valid`() {
        assertEquals(IconKey("clock"), autoRoutineIcon(null))
        assertEquals(IconKey("moon"), autoRoutineIcon(LocalTime.of(0, 0)))
        assertEquals(IconKey("moon"), autoRoutineIcon(LocalTime.of(4, 59)))
        assertEquals(IconKey("sunrise"), autoRoutineIcon(LocalTime.of(5, 0)))
        assertEquals(IconKey("sunrise"), autoRoutineIcon(LocalTime.of(11, 59)))
        assertEquals(IconKey("sun"), autoRoutineIcon(LocalTime.of(12, 0)))
        assertEquals(IconKey("sun"), autoRoutineIcon(LocalTime.of(17, 59)))
        assertEquals(IconKey("moon"), autoRoutineIcon(LocalTime.of(18, 0)))
        assertEquals(IconKey("moon"), autoRoutineIcon(LocalTime.of(23, 59)))

        val explicit = Routine(
            id = RoutineId("r1"),
            name = "Gym",
            time = RoutineTime(LocalTime.of(6, 0)),
            icon = IconKey("dumbbell"),
        )
        assertEquals(IconKey("dumbbell"), resolveRoutineIcon(explicit))

        val automatic = explicit.copy(icon = IconKey.AUTOMATIC)
        assertEquals(IconKey("sunrise"), resolveRoutineIcon(automatic))

        val habitOnlyIcon = explicit.copy(icon = IconKey("tooth"))
        assertEquals(IconKey("sunrise"), resolveRoutineIcon(habitOnlyIcon))

        val untimedAuto = Routine(id = RoutineId("r2"), name = "Any")
        assertEquals(IconKey("clock"), resolveRoutineIcon(untimedAuto))
    }

    @Test
    public fun `isFinished treats avoid as finished once logged and check or percent at 100`() {
        assertFalse(isFinished(HabitKind.CHECK, null))
        assertFalse(isFinished(HabitKind.CHECK, 0))
        assertFalse(isFinished(HabitKind.CHECK, 99))
        assertTrue(isFinished(HabitKind.CHECK, 100))

        assertFalse(isFinished(HabitKind.PERCENT, null))
        assertFalse(isFinished(HabitKind.PERCENT, 0))
        assertFalse(isFinished(HabitKind.PERCENT, 40))
        assertTrue(isFinished(HabitKind.PERCENT, 100))

        assertFalse(isFinished(HabitKind.AVOID, null))
        assertTrue(isFinished(HabitKind.AVOID, 0))
        assertTrue(isFinished(HabitKind.AVOID, 100))
    }

    @Test
    public fun `currentRoutineIndex handles null due, equal start and end, and post-window fallback`() {
        val morning = Routine(
            id = RoutineId("morning"),
            name = "Morning",
            time = RoutineTime(start = LocalTime.of(6, 0), end = LocalTime.of(7, 0)),
        )
        val sameStartEnd = Routine(
            id = RoutineId("open"),
            name = "Open",
            time = RoutineTime(start = LocalTime.of(10, 0), end = LocalTime.of(10, 0)),
        )
        val evening = Routine(
            id = RoutineId("evening"),
            name = "Evening",
            time = RoutineTime(start = LocalTime.of(18, 0), end = LocalTime.of(19, 0)),
        )

        // With due = null, all routines count; equal start/end stays running until midnight.
        assertEquals(1, currentRoutineIndex(listOf(morning, sameStartEnd), minute = 900, due = null))
        // After the last routine has ended and no routine runs, pick the latest-starting routine.
        assertEquals(1, currentRoutineIndex(listOf(morning, evening), minute = 1200, due = null))
        // Empty routines list returns null.
        assertNull(currentRoutineIndex(emptyList(), minute = 600, due = null))
    }

    @Test
    public fun `routineTimeline handles all stops complete for both untimed and timed timelines`() {
        val untimed = Routine(id = RoutineId("u1"), name = "Anytime")
        val habit = Habit(
            id = HabitId("h1"),
            name = "Read",
            kind = HabitKind.CHECK,
            startDate = TEST_DAY,
            schedule = listOf(ScheduleSegment(TEST_DAY, WeekdayMask.EVERY_DAY)),
            routineIds = listOf(untimed.id),
        )
        val untimedDone = routineTimeline(
            items = listOf(DayItem(habit = habit, value = 100, hasNote = false)),
            routines = listOf(untimed),
            minute = 600,
        )
        assertEquals(StopMark.NONE, untimedDone.single().mark)
        assertFalse(untimedDone.single().featured)
        assertTrue(untimedDone.single().complete)

        val timed = Routine(id = RoutineId("t1"), name = "Morning", time = RoutineTime(LocalTime.of(8, 0)))
        val timedHabit = habit.copy(routineIds = listOf(timed.id))
        val timedDone = routineTimeline(
            items = listOf(DayItem(habit = timedHabit, value = 100, hasNote = false)),
            routines = listOf(timed),
            minute = 600,
        )
        assertEquals(StopMark.NONE, timedDone.single().mark)
        assertFalse(timedDone.single().featured)
        assertFalse(timedDone.single().passed)
    }

    private fun parseRoutines(array: JsonArray): List<Routine> = array.map { element ->
        val obj = element.jsonObject
        val start = obj["start_time"].stringOrNull()
        Routine(
            id = RoutineId(obj.getValue("id").jsonPrimitive.content),
            name = obj.getValue("name").jsonPrimitive.content,
            position = obj.getValue("position").jsonPrimitive.int,
            time = parseWireTime(start)?.let { RoutineTime(it) },
        )
    }.sortedBy { it.position }

    private fun JsonElement?.stringOrNull(): String? =
        if (this == null || this is JsonNull) null else jsonPrimitive.content

    private fun JsonElement?.intOrNull(): Int? = if (this == null || this is JsonNull) null else jsonPrimitive.int

    private data class ExpectedStop(
        val stop: String?,
        val mark: String,
        val featured: Boolean,
        val passed: Boolean,
        val finished: Int,
        val total: Int,
    )

    private companion object {
        private val TEST_DAY: LocalDate = LocalDate.of(2026, 3, 2)
        private const val EXPECTED_TIMELINE_CASES = 9
        private const val EXPECTED_CURRENT_CASES = 11
    }
}
