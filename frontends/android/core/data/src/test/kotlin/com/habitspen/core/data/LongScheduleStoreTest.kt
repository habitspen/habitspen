package com.habitspen.core.data

import com.habitspen.core.domain.limits.MAX_SCHEDULE_SEGMENTS
import com.habitspen.core.domain.scoring.shortenSchedule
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Verifies Stage A handling of habits with >60 schedule parts: stored, loaded, scored, and ticked
 * with every part intact, and shortening never alters past due days or scores (03b §2.3, stage-a.md §4).
 * Parity: C6.
 */
public class LongScheduleStoreTest {

    @Test
    public fun `long schedule habits load, score, and tick intact without changing any past day`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val root = Json.parseToJsonElement(SharedFiles.readSharedText("scoring-cases.json")).jsonObject
        val cases = root.getValue("long_schedules").jsonArray
        assertTrue(cases.size >= 5)
        for (element in cases) {
            verifyLongScheduleCase(element.jsonObject, dispatcher)
        }
    }

    /** The server takes 60 parts: longer days go up shortened, or stay here and the person is told. */
    @Test
    public fun `long schedules are shortened before they go up, or held back`() {
        val root = Json.parseToJsonElement(SharedFiles.readSharedText("scoring-cases.json")).jsonObject
        var heldBack = 0
        for (element in root.getValue("long_schedules").jsonArray) {
            val fixture = element.jsonObject.getValue("habit").jsonObject
            val habit = parseHabit(fixture, parseRawSchedule(fixture.getValue("schedule").jsonArray))
            val expected = shortenSchedule(habit.schedule, habit.startDate)
            if (expected == null) heldBack++
            syncTest { sendLongSchedule(habit.copy(id = HabitId(uuid(1))), expected) }
        }
        assertTrue(heldBack > 0, "no case that can't be shortened")
    }

    private suspend fun SyncWorld.sendLongSchedule(habit: Habit, expected: List<ScheduleSegment>?) {
        val phone = signedInPhone()
        phone.store.applyTurn { habits.put(habit = habit, dirty = true) }
        phone.store.logEntry(habit.id, habit.startDate, value = 100).saved()
        moment()
        assertTrue(phone.store.sync.syncNow(), "${phone.status}")

        if (expected == null) {
            assertEquals(emptyList<String>(), account.habitNames)
            assertTrue(account.entries.isEmpty())
            val told = listOf("${habit.name} can't sync: its days changed too many times.")
            assertEquals(told, phone.status.onlyOnThisPhone)
            assertEquals(habit.schedule, phone.snapshot.habits.single().schedule)
        } else {
            val sent = account.habits.single().schedule.map {
                ScheduleSegment(start = requireDay(it.start), weekdays = WeekdayMask(it.weekdays))
            }
            assertEquals(expected, sent)
            assertEquals(1, account.entries.size)
            assertEquals(emptyList<String>(), phone.status.onlyOnThisPhone)
            assertEquals(expected, phone.snapshot.habits.single().schedule)
        }
    }

    private suspend fun verifyLongScheduleCase(obj: JsonObject, dispatcher: CoroutineDispatcher) {
        val caseName = obj.getValue("name").jsonPrimitive.content
        val habitObj = obj.getValue("habit").jsonObject
        val rawSchedule = parseRawSchedule(habitObj.getValue("schedule").jsonArray)
        val habit = parseHabit(habitObj, rawSchedule)
        val expectedDays = obj.getValue("expected").jsonObject.entries.associate { (dayText, elem) ->
            requireDay(dayText) to elem.jsonPrimitive.boolean
        }

        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(expectedDays.keys.max()))
            try {
                store.applyTurn { habits.put(habit = habit, dirty = false) }
                val loaded = store.requireSnapshot().habits.single()
                assertEquals(habit.schedule, loaded.schedule, "$caseName: full schedule must be preserved")
                assertExpectedDueDays(store, expectedDays, caseName)
                verifyTickAndShorten(store, loaded, rawSchedule, expectedDays, caseName)
            } finally {
                store.close()
            }
        }
    }

    private fun assertExpectedDueDays(store: HabitStore, expectedDays: Map<LocalDate, Boolean>, caseName: String) {
        val snap = store.requireSnapshot()
        for ((day, expectedDue) in expectedDays) {
            assertEquals(if (expectedDue) 1 else 0, snap.dayView(day).totals.due, "$caseName on $day")
        }
    }

    private suspend fun verifyTickAndShorten(
        store: HabitStore,
        loaded: Habit,
        rawSchedule: List<ScheduleSegment>,
        expectedDays: Map<LocalDate, Boolean>,
        caseName: String,
    ) {
        val tickDay = expectedDays.entries.first { it.value }.key
        store.logEntry(loaded.id, tickDay, 100)
        assertEquals(100.0, store.requireSnapshot().dayView(tickDay).totals.score, caseName)
        assertEquals(loaded.schedule, store.requireSnapshot().habits.single().schedule, caseName)

        val shortened = shortenSchedule(rawSchedule, loaded.startDate) ?: return
        assertTrue(shortened.size <= MAX_SCHEDULE_SEGMENTS)
        val scoresBefore = expectedDays.keys.associateWith { store.requireSnapshot().dayView(it).totals }
        store.applyTurn {
            habits.put(
                loaded.copy(schedule = normalizeSchedule(shortened), updatedAt = loaded.updatedAt + 1L),
                dirty = true,
            )
        }
        for ((day, beforeTotals) in scoresBefore) {
            assertEquals(beforeTotals, store.requireSnapshot().dayView(day).totals, "$caseName shortened $day")
        }
    }

    private fun parseHabit(obj: JsonObject, rawSchedule: List<ScheduleSegment>): Habit {
        val id = obj["id"]?.jsonPrimitive?.content ?: "long-h"
        val startDate = requireDay(obj.getValue("start_date").jsonPrimitive.content)
        val archivedOn = obj["archived_on"]?.let { if (it is JsonNull) null else requireDay(it.jsonPrimitive.content) }
        return Habit(
            id = HabitId(id),
            name = id,
            kind = HabitKind.fromWire(obj.getValue("kind").jsonPrimitive.content),
            importance = Importance.fromWire(obj.getValue("weight").jsonPrimitive.int),
            startDate = startDate,
            archivedOn = archivedOn,
            schedule = normalizeSchedule(rawSchedule),
            updatedAt = 1L,
        )
    }

    private fun parseRawSchedule(array: JsonArray): List<ScheduleSegment> = array.map { elem ->
        val seg = elem.jsonObject
        ScheduleSegment(
            start = requireDay(seg.getValue("start").jsonPrimitive.content),
            weekdays = WeekdayMask(seg.getValue("weekdays").jsonPrimitive.int),
        )
    }

    private fun requireDay(raw: String): LocalDate = checkNotNull(parseWireDay(raw)) { "Invalid ISO date: $raw" }
}
