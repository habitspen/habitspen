package com.habitspen.core.domain.scoring

import com.habitspen.core.domain.limits.MAX_SCHEDULE_SEGMENTS
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.normalizeSchedule
import com.habitspen.core.model.parseWireDay
import com.habitspen.core.testing.SharedFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import java.time.LocalDate
import kotlin.test.assertTrue

/**
 * Validates every one of the 112 cross-platform cases in `shared/scoring-cases.json` (SH-17, 03b §5).
 */
public class ScoringCasesTest {

    @TestFactory
    public fun `all shared scoring cases match the server`(): List<DynamicTest> {
        val root = Json.parseToJsonElement(SharedFiles.readSharedText("scoring-cases.json")).jsonObject
        val unknownKeys = root.keys - KNOWN_TOP_LEVEL_KEYS
        assertTrue(unknownKeys.isEmpty(), "Unexpected top-level keys in scoring-cases.json: $unknownKeys")

        for (group in CASE_GROUPS) {
            val array = checkNotNull(root[group]?.jsonArray) { "Missing group `$group` in scoring-cases.json" }
            assertTrue(array.size >= MIN_CASES_PER_GROUP, "Group `$group` has fewer than $MIN_CASES_PER_GROUP cases")
        }

        val tests = ArrayList<DynamicTest>(EXPECTED_TOTAL_CASES)
        val seenNames = HashSet<String>(EXPECTED_TOTAL_CASES)
        fun addCase(displayName: String, body: () -> Unit) {
            assertTrue(seenNames.add(displayName), "Duplicate test case name: $displayName")
            tests.add(dynamicTest(displayName, body))
        }

        addOneDecimalCases(root.getValue("one_decimal").jsonArray, ::addCase)
        addIsSuccessCases(root.getValue("is_success").jsonArray, ::addCase)
        addScheduledCases(root.getValue("scheduled").jsonArray, ::addCase)
        addChangeWeekdaysCases(root.getValue("change_weekdays").jsonArray, ::addCase)
        addLongScheduleCases(root.getValue("long_schedules").jsonArray, ::addCase)
        addDayScoreCases(root.getValue("day_score").jsonArray, ::addCase)
        addDaysCases(root.getValue("days").jsonArray, ::addCase)
        addStreakCases(root.getValue("streaks").jsonArray, ::addCase)
        addWindowStatsCases(root.getValue("window_stats").jsonArray, ::addCase)

        assertEquals(EXPECTED_TOTAL_CASES, tests.size, "Total shared scoring case count changed")
        return tests
    }

    private fun addOneDecimalCases(cases: JsonArray, addCase: (String, () -> Unit) -> Unit) {
        cases.forEachIndexed { index, element ->
            val obj = element.jsonObject
            val note = obj.getValue("note").jsonPrimitive.content
            addCase("one_decimal #${index + 1} ($note)") {
                val numerator = obj.getValue("numerator").jsonPrimitive.long
                val denominator = obj.getValue("denominator").jsonPrimitive.long
                val expected = obj.getValue("expected").jsonPrimitive.double
                assertEquals(expected, oneDecimal(numerator = numerator, denominator = denominator))
            }
        }
    }

    private fun addIsSuccessCases(cases: JsonArray, addCase: (String, () -> Unit) -> Unit) {
        cases.forEachIndexed { index, element ->
            val obj = element.jsonObject
            val kind = obj.getValue("kind").jsonPrimitive.content
            val value = obj.getValue("value").intOrNull()
            addCase("is_success #${index + 1} ($kind, ${value?.toString() ?: "null"})") {
                val expected = obj.getValue("expected").jsonPrimitive.boolean
                assertEquals(expected, isSuccess(HabitKind.fromWire(kind), value))
            }
        }
    }

    private fun addScheduledCases(cases: JsonArray, addCase: (String, () -> Unit) -> Unit) {
        for (element in cases) {
            val obj = element.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            addCase("scheduled: $name") {
                val plan = Plan(parseHabit(obj.getValue("habit").jsonObject))
                for ((dayText, expectedElem) in obj.getValue("expected").jsonObject) {
                    assertEquals(expectedElem.jsonPrimitive.boolean, plan.isScheduled(requireDay(dayText)), dayText)
                }
            }
        }
    }

    private fun addChangeWeekdaysCases(cases: JsonArray, addCase: (String, () -> Unit) -> Unit) {
        for (element in cases) {
            val obj = element.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            addCase("change_weekdays: $name") {
                val schedule = parseRawSchedule(obj.getValue("schedule").jsonArray)
                val weekdays = WeekdayMask(obj.getValue("weekdays").jsonPrimitive.int)
                val effectiveFrom = requireDay(obj.getValue("effective_from").jsonPrimitive.content)
                val expected = parseRawSchedule(obj.getValue("expected").jsonArray)
                assertEquals(expected, changeWeekdays(schedule, weekdays, effectiveFrom))
            }
        }
    }

    private fun addLongScheduleCases(cases: JsonArray, addCase: (String, () -> Unit) -> Unit) {
        for (element in cases) {
            val obj = element.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            addCase("long_schedules: $name") {
                val habitObj = obj.getValue("habit").jsonObject
                val rawSchedule = parseRawSchedule(habitObj.getValue("schedule").jsonArray)
                val habit = parseHabit(habitObj)
                val originalPlan = Plan(habit)
                val shortenedElem = obj.getValue("shortened")
                val expectedShortened = if (shortenedElem is JsonNull) {
                    null
                } else {
                    parseRawSchedule(shortenedElem.jsonArray)
                }
                val actualShortened = shortenSchedule(rawSchedule, habit.startDate)
                assertEquals(expectedShortened, actualShortened)

                val expectedDays = obj.getValue("expected").jsonObject
                for ((dayText, expectedDue) in expectedDays) {
                    assertEquals(expectedDue.jsonPrimitive.boolean, originalPlan.isScheduled(requireDay(dayText)))
                }
                if (actualShortened != null) {
                    assertTrue(actualShortened.size <= MAX_SCHEDULE_SEGMENTS)
                    val shortPlan = Plan(habit.copy(schedule = normalizeSchedule(actualShortened)))
                    for ((dayText, expectedDue) in expectedDays) {
                        assertEquals(expectedDue.jsonPrimitive.boolean, shortPlan.isScheduled(requireDay(dayText)))
                    }
                }
            }
        }
    }

    private fun addDayScoreCases(cases: JsonArray, addCase: (String, () -> Unit) -> Unit) {
        for (element in cases) {
            val obj = element.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            addCase("day_score: $name") {
                val items = obj.getValue("items").jsonArray.map { pairElem ->
                    val pair = pairElem.jsonArray
                    Counted(
                        kind = HabitKind.CHECK,
                        importance = pair[0].jsonPrimitive.int,
                        value = pair[1].intOrNull(),
                    )
                }
                val expected = obj.getValue("expected").doubleOrNull()
                assertEquals(expected, dayScore(items))
            }
        }
    }

    private fun addDaysCases(cases: JsonArray, addCase: (String, () -> Unit) -> Unit) {
        for (element in cases) {
            val obj = element.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            addCase("days: $name") {
                val day = requireDay(obj.getValue("day").jsonPrimitive.content)
                val habits = obj.getValue("habits").jsonArray.map { parseHabit(it.jsonObject) }
                val logs = obj.getValue("values").jsonObject.entries.associate { (id, valueElem) ->
                    HabitId(id) to HabitLog.of(mapOf(day to valueElem.jsonPrimitive.int))
                }
                val expected = obj.getValue("expected").jsonObject
                val expectedCounted = expected.getValue("counted").jsonArray.map { it.jsonPrimitive.content }
                val expectedTotals = DayTotals(
                    score = expected.getValue("score").doubleOrNull(),
                    due = expected.getValue("due").jsonPrimitive.int,
                    done = expected.getValue("done").jsonPrimitive.int,
                    complete = expected.getValue("complete").jsonPrimitive.int,
                    logged = expected.getValue("logged").jsonPrimitive.int,
                )

                val view = dayView(day, habits, logs, emptySet())
                assertEquals(expectedCounted, view.items.map { it.habit.id.value })
                assertEquals(expectedTotals, view.totals)

                val points = dayPoints(habits = habits, logs = logs, start = day, end = day)
                assertEquals(1, points.size)
                assertEquals(expectedTotals, points.single().totals)
            }
        }
    }

    private fun addStreakCases(cases: JsonArray, addCase: (String, () -> Unit) -> Unit) {
        for (element in cases) {
            val obj = element.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            addCase("streaks: $name") {
                val plan = Plan(parseHabit(obj.getValue("habit").jsonObject))
                val log = parseLog(obj)
                val today = requireDay(obj.getValue("today").jsonPrimitive.content)
                val expectedObj = obj.getValue("expected").jsonObject
                val expected = Streaks(
                    current = expectedObj.getValue("current").jsonPrimitive.int,
                    best = expectedObj.getValue("best").jsonPrimitive.int,
                )

                assertEquals(expected, streaks(plan, log, today))
                val viaTable = StreakTable.build(plan, log, today)?.on(today) ?: streaks(plan, log, today)
                assertEquals(expected, viaTable)
            }
        }
    }

    private fun addWindowStatsCases(cases: JsonArray, addCase: (String, () -> Unit) -> Unit) {
        for (element in cases) {
            val obj = element.jsonObject
            val name = obj.getValue("name").jsonPrimitive.content
            addCase("window_stats: $name") {
                val plan = Plan(parseHabit(obj.getValue("habit").jsonObject))
                val log = parseLog(obj)
                val today = requireDay(obj.getValue("today").jsonPrimitive.content)
                val window = obj.getValue("window").jsonPrimitive.int
                val expectedObj = obj.getValue("expected").jsonObject
                val expected = WindowStats(
                    rate = expectedObj.getValue("rate").doubleOrNull(),
                    average = expectedObj.getValue("average").doubleOrNull(),
                )
                assertEquals(expected, windowStats(plan, log, today, window))
            }
        }
    }

    private fun parseHabit(obj: JsonObject): Habit {
        val id = obj["id"]?.jsonPrimitive?.content ?: "h"
        val startDate = requireDay(obj.getValue("start_date").jsonPrimitive.content)
        val archivedOn = obj["archived_on"]?.let { if (it is JsonNull) null else requireDay(it.jsonPrimitive.content) }
        val schedule = normalizeSchedule(parseRawSchedule(obj.getValue("schedule").jsonArray))
        return Habit(
            id = HabitId(id),
            name = id,
            kind = HabitKind.fromWire(obj.getValue("kind").jsonPrimitive.content),
            importance = Importance.fromWire(obj.getValue("weight").jsonPrimitive.int),
            startDate = startDate,
            archivedOn = archivedOn,
            schedule = schedule,
        )
    }

    private fun parseRawSchedule(array: JsonArray): List<ScheduleSegment> = array.map { elem ->
        val seg = elem.jsonObject
        ScheduleSegment(
            start = requireDay(seg.getValue("start").jsonPrimitive.content),
            weekdays = WeekdayMask(seg.getValue("weekdays").jsonPrimitive.int),
        )
    }

    private fun parseLog(caseObj: JsonObject): HabitLog {
        val byDay = HashMap<LocalDate, Int>()
        val runs = caseObj["value_runs"]?.jsonArray
        if (runs != null) {
            for (runElem in runs) {
                val run = runElem.jsonArray
                var day = requireDay(run[0].jsonPrimitive.content)
                val last = requireDay(run[1].jsonPrimitive.content)
                val value = run[2].jsonPrimitive.int
                while (!day.isAfter(last)) {
                    byDay[day] = value
                    day = day.plusDays(1)
                }
            }
        }
        val values = caseObj.getValue("values").jsonObject
        for ((dayText, valueElem) in values) {
            byDay[requireDay(dayText)] = valueElem.jsonPrimitive.int
        }
        return HabitLog.of(byDay)
    }

    private fun requireDay(raw: String): LocalDate =
        checkNotNull(parseWireDay(raw)) { "Invalid ISO date in fixture: $raw" }

    private fun kotlinx.serialization.json.JsonElement.intOrNull(): Int? =
        if (this is JsonNull) null else (this as JsonPrimitive).int

    private fun kotlinx.serialization.json.JsonElement.doubleOrNull(): Double? =
        if (this is JsonNull) null else (this as JsonPrimitive).double

    private companion object {
        const val MIN_CASES_PER_GROUP = 5
        const val EXPECTED_TOTAL_CASES = 112
        val CASE_GROUPS = listOf(
            "one_decimal",
            "is_success",
            "scheduled",
            "change_weekdays",
            "long_schedules",
            "day_score",
            "days",
            "streaks",
            "window_stats",
        )
        val KNOWN_TOP_LEVEL_KEYS = setOf("about") + CASE_GROUPS
    }
}
