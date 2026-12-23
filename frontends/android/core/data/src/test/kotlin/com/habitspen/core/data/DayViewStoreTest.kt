package com.habitspen.core.data

import com.habitspen.core.domain.scoring.DayTotals
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.normalizeSchedule
import com.habitspen.core.model.parseWireDay
import com.habitspen.core.testing.SharedFiles
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import java.time.LocalDate

/**
 * Runs all 8 `days` cases from `shared/scoring-cases.json` end-to-end through `habits.db` and
 * [HabitStore] (stage-a.md §3 A6, §4). Parity: SH-17.
 */
public class DayViewStoreTest {

    @TestFactory
    public fun `shared days cases match through HabitStore`(): List<DynamicTest> {
        val root = Json.parseToJsonElement(SharedFiles.readSharedText("scoring-cases.json")).jsonObject
        val cases = root.getValue("days").jsonArray
        assertEquals(EXPECTED_DAYS_CASES, cases.size)

        return cases.map { element ->
            val obj = element.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            dynamicTest("days through store: $name") {
                runDaysCase(obj)
            }
        }
    }

    private fun runDaysCase(obj: JsonObject) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val day = requireDay(obj.getValue("day").jsonPrimitive.content)
        val habits = obj.getValue("habits").jsonArray.mapIndexed { index, elem ->
            parseHabit(elem.jsonObject, position = index)
        }
        val values = obj.getValue("values").jsonObject
        val expected = obj.getValue("expected").jsonObject
        val expectedCounted = expected.getValue("counted").jsonArray.map { it.jsonPrimitive.content }
        val expectedTotals = DayTotals(
            score = expected.getValue("score").doubleOrNull(),
            due = expected.getValue("due").jsonPrimitive.int,
            done = expected.getValue("done").jsonPrimitive.int,
            complete = expected.getValue("complete").jsonPrimitive.int,
            logged = expected.getValue("logged").jsonPrimitive.int,
        )

        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(day))
            try {
                store.applyTurn {
                    for (habit in habits) {
                        this.habits.put(habit = habit, dirty = false)
                    }
                    for ((id, valueElem) in values) {
                        entries.put(
                            entry = Entry(
                                habitId = HabitId(id),
                                day = day,
                                value = valueElem.jsonPrimitive.int,
                                updatedAt = 1L,
                            ),
                            dirty = false,
                        )
                    }
                }
                val snap = store.requireSnapshot()
                val view = snap.dayView(day)
                assertEquals(expectedCounted, view.items.map { it.habit.id.value })
                assertEquals(expectedTotals, view.totals)

                val points = snap.scores(start = day, end = day)
                assertEquals(1, points.size)
                assertEquals(expectedTotals, points.single().totals)
            } finally {
                store.close()
            }
        }
    }

    private fun parseHabit(obj: JsonObject, position: Int): Habit {
        val id = obj.getValue("id").jsonPrimitive.content
        val startDate = requireDay(obj.getValue("start_date").jsonPrimitive.content)
        val archivedOn = obj["archived_on"]?.let { if (it is JsonNull) null else requireDay(it.jsonPrimitive.content) }
        val schedule = normalizeSchedule(parseSchedule(obj.getValue("schedule").jsonArray))
        return Habit(
            id = HabitId(id),
            name = id,
            kind = HabitKind.fromWire(obj.getValue("kind").jsonPrimitive.content),
            importance = Importance.fromWire(obj.getValue("weight").jsonPrimitive.int),
            startDate = startDate,
            archivedOn = archivedOn,
            schedule = schedule,
            position = position,
            updatedAt = 1L,
        )
    }

    private fun parseSchedule(array: JsonArray): List<ScheduleSegment> = array.map { elem ->
        val seg = elem.jsonObject
        ScheduleSegment(
            start = requireDay(seg.getValue("start").jsonPrimitive.content),
            weekdays = WeekdayMask(seg.getValue("weekdays").jsonPrimitive.int),
        )
    }

    private fun requireDay(raw: String): LocalDate =
        checkNotNull(parseWireDay(raw)) { "Invalid ISO date in fixture: $raw" }

    private fun kotlinx.serialization.json.JsonElement.doubleOrNull(): Double? =
        if (this is JsonNull) null else (this as JsonPrimitive).double

    private companion object {
        const val EXPECTED_DAYS_CASES = 8
    }
}
