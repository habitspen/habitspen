package com.habitspen.core.domain.scoring

import com.habitspen.core.model.Entry
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.normalizeSchedule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import java.time.LocalDate
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Ports Flutter's `streak_table_test.dart` (18 mixed habits across 212+ days plus two ticks)
 * and verifies fallback, [HabitLog], [habitStats], [dayPoints], and validation edge cases (SH-17, 03b §2.4, §5).
 */
public class StreakTableTest {

    @Test
    public fun `streak tables match streaks on every day across 18 habits and after two ticks`() {
        val today = LocalDate.of(2026, 6, 30)
        val first = today.minusDays(200)
        val habits = buildMixedHabits(first = first, today = today)
        val plans = habits.map { Plan(it) }
        val logs = generateRandomLogs(habits = habits, first = first, today = today, rng = Random(11L))
        val tables = Array(habits.size) { i -> StreakTable.build(plans[i], logs[i], today) }

        assertTablesMatchStreaks(
            habits = habits,
            plans = plans,
            logs = logs,
            tables = tables,
            start = first.minusDays(12),
            end = today,
        )

        // Two ticks rebuild only those two habits' tables; all 18 stay exact.
        logs[2] = logs[2].with(today.minusDays(30), 0)
        tables[2] = StreakTable.build(plans[2], logs[2], today)
        logs[3] = logs[3].with(today.minusDays(1), 100)
        tables[3] = StreakTable.build(plans[3], logs[3], today)
        assertTablesMatchStreaks(
            habits = habits,
            plans = plans,
            logs = logs,
            tables = tables,
            start = first.minusDays(12),
            end = today,
        )
    }

    private fun buildMixedHabits(first: LocalDate, today: LocalDate): List<Habit> = List(18) { i ->
        val start = first.plusDays(i * 7L)
        val segments = buildList {
            add(ScheduleSegment(start, WeekdayMask(if (i % 2 == 0) 127 else 0x1F)))
            if (i % 4 == 1) {
                add(ScheduleSegment(first.plusDays(90), WeekdayMask(0x55)))
            }
        }
        Habit(
            id = HabitId("h$i"),
            name = "Habit $i",
            kind = HabitKind.entries[i % 3],
            startDate = start,
            schedule = normalizeSchedule(segments),
            archivedOn = if (i % 6 == 5) today.minusDays(40) else null,
            importance = Importance.fromWire(1 + i % 3),
            position = i,
        )
    }

    private fun generateRandomLogs(
        habits: List<Habit>,
        first: LocalDate,
        today: LocalDate,
        rng: Random,
    ): Array<HabitLog> {
        val valuesPool = intArrayOf(0, 40, 100, 100, 100)
        return Array(habits.size) { i ->
            val entries = ArrayList<Entry>()
            var day = first.minusDays(10)
            while (!day.isAfter(today)) {
                if (rng.nextDouble() < 0.6) {
                    entries.add(
                        Entry(
                            habitId = habits[i].id,
                            day = day,
                            value = valuesPool[rng.nextInt(valuesPool.size)],
                        ),
                    )
                }
                day = day.plusDays(1)
            }
            HabitLog.of(entries)
        }
    }

    private fun assertTablesMatchStreaks(
        habits: List<Habit>,
        plans: List<Plan>,
        logs: Array<HabitLog>,
        tables: Array<StreakTable?>,
        start: LocalDate,
        end: LocalDate,
    ) {
        var day = start
        while (!day.isAfter(end)) {
            for (i in habits.indices) {
                val fast = tables[i]?.on(day) ?: streaks(plans[i], logs[i], day)
                val slow = streaks(plans[i], logs[i], day)
                assertEquals(slow, fast, "${habits[i].name} (${habits[i].kind}) on $day")
            }
            day = day.plusDays(1)
        }
    }

    @Test
    public fun `habit started 4000 days ago skips table build and matches streaks fallback`() {
        val today = LocalDate.of(2026, 6, 30)
        val start = today.minusDays(4000)
        val habit = Habit(
            id = HabitId("ancient"),
            name = "Ancient",
            kind = HabitKind.CHECK,
            startDate = start,
            schedule = listOf(ScheduleSegment(start, WeekdayMask.EVERY_DAY)),
        )
        val plan = Plan(habit)
        val byDay = HashMap<LocalDate, Int>()
        var d = today.minusDays(5)
        while (!d.isAfter(today)) {
            byDay[d] = 100
            d = d.plusDays(1)
        }
        val log = HabitLog.of(byDay)

        assertNull(StreakTable.build(plan, log, today))
        assertEquals(Streaks(current = 6, best = 6), streaks(plan, log, today))
    }

    @Test
    public fun `StreakTable handles future starts, before-first lookups, and after-today lookups`() {
        val today = LocalDate.of(2026, 3, 10)
        val futureHabit = Habit(
            id = HabitId("future"),
            name = "Future",
            kind = HabitKind.CHECK,
            startDate = today.plusDays(1),
            schedule = emptyList(),
        )
        assertNull(StreakTable.build(Plan(futureHabit), HabitLog.EMPTY, today))

        val habit = Habit(
            id = HabitId("h1"),
            name = "Read",
            kind = HabitKind.CHECK,
            startDate = LocalDate.of(2026, 3, 5),
            schedule = emptyList(),
        )
        val log = HabitLog.of(mapOf(LocalDate.of(2026, 3, 5) to 100, LocalDate.of(2026, 3, 6) to 100))
        val table = assertNotNull(StreakTable.build(Plan(habit), log, today))

        assertEquals(Streaks(current = 0, best = 0), table.on(LocalDate.of(2026, 3, 4)))
        assertEquals(Streaks(current = 1, best = 1), table.on(LocalDate.of(2026, 3, 5)))
        assertEquals(Streaks(current = 2, best = 2), table.on(LocalDate.of(2026, 3, 6)))
        assertEquals(Streaks(current = 2, best = 2), table.on(LocalDate.of(2026, 3, 7)))
        assertEquals(Streaks(current = 0, best = 2), table.on(LocalDate.of(2026, 3, 8)))
        assertNull(table.on(today.plusDays(1)))
    }

    @Test
    public fun `HabitLog immutable mutations, equality, and bounds work cleanly`() {
        val d1 = LocalDate.of(2026, 3, 2)
        val d2 = LocalDate.of(2026, 3, 4)
        val d3 = LocalDate.of(2026, 3, 6)

        assertNull(HabitLog.EMPTY.firstDay)
        assertNull(HabitLog.EMPTY.valueOn(d1))
        assertEquals(HabitLog.EMPTY, HabitLog.of(emptyList()))
        assertEquals(HabitLog.EMPTY, HabitLog.of(emptyMap()))
        assertTrue(HabitLog.EMPTY.with(day = d1, value = null) === HabitLog.EMPTY)

        val log = HabitLog.EMPTY
            .with(d2, 50)
            .with(d1, 100)
            .with(d3, 0)
        assertEquals(d1, log.firstDay)
        assertEquals(100, log.valueOn(d1))
        assertEquals(50, log.valueOn(d2))
        assertEquals(0, log.valueOn(d3))
        assertNull(log.valueOn(LocalDate.of(2026, 3, 5)))

        assertTrue(log.with(d2, 50) === log)
        val updated = log.with(d2, 80)
        assertEquals(50, log.valueOn(d2))
        assertEquals(80, updated.valueOn(d2))
        assertNotEquals(log, updated)

        val removedMiddle = updated.with(day = d2, value = null)
        assertNull(removedMiddle.valueOn(d2))
        assertEquals(100, removedMiddle.valueOn(d1))
        assertEquals(0, removedMiddle.valueOn(d3))

        val single = HabitLog.EMPTY.with(d1, 100)
        assertEquals(HabitLog.EMPTY, single.with(day = d1, value = null))

        val fromEntries = HabitLog.of(
            listOf(
                Entry(HabitId("h"), d1, 40),
                Entry(HabitId("h"), d1, 100),
                Entry(HabitId("h"), d3, 0),
            ),
        )
        assertEquals(removedMiddle, fromEntries)
        assertEquals(removedMiddle.hashCode(), fromEntries.hashCode())
        assertTrue(fromEntries.toString().contains("size=2"))
        assertNotEquals(fromEntries, "not-a-log")

        assertThrows(IllegalArgumentException::class.java) { HabitLog.EMPTY.with(d1, -1) }
        assertThrows(IllegalArgumentException::class.java) { HabitLog.EMPTY.with(d1, 101) }
        assertThrows(IllegalArgumentException::class.java) { HabitLog.of(mapOf(d1 to 101)) }
    }

    @Test
    public fun `habitStats, dayPoints, dayView notes, and parameter guards behave as specified`() {
        val start = LocalDate.of(2026, 3, 1)
        val today = LocalDate.of(2026, 3, 10)
        val habit = Habit(
            id = HabitId("study"),
            name = "Study",
            kind = HabitKind.PERCENT,
            startDate = start,
            schedule = listOf(ScheduleSegment(start, WeekdayMask.EVERY_DAY)),
        )
        val log = HabitLog.of(
            mapOf(
                LocalDate.of(2026, 3, 8) to 50,
                LocalDate.of(2026, 3, 9) to 100,
                LocalDate.of(2026, 3, 10) to 0,
                LocalDate.of(2026, 3, 12) to 100,
            ),
        )
        val stats = habitStats(habit, log, today)
        assertEquals(Streaks(current = 0, best = 2), stats.streaks)
        assertEquals(2, stats.totalDone)
        assertNotNull(stats.rate7)
        assertNotNull(stats.average7)
        assertNotNull(stats.rate30)
        assertNotNull(stats.average30)
        assertNotNull(stats.rate90)
        assertNotNull(stats.average90)

        val view = dayView(
            day = LocalDate.of(2026, 3, 9),
            habits = listOf(habit),
            logs = mapOf(habit.id to log),
            withNote = setOf(habit.id),
        )
        assertEquals(1, view.items.size)
        assertTrue(view.items.single().hasNote)
        assertTrue(view.totals.isPerfect)

        assertEquals(
            emptyList<DayPoint>(),
            dayPoints(habits = listOf(habit), logs = mapOf(habit.id to log), start = today, end = start),
        )
        val multiDay = dayPoints(
            habits = listOf(habit),
            logs = mapOf(habit.id to log),
            start = LocalDate.of(2026, 3, 8),
            end = today,
        )
        assertEquals(3, multiDay.size)
        assertEquals(50.0, multiDay[0].totals.score)
        assertEquals(100.0, multiDay[1].totals.score)
        assertEquals(0.0, multiDay[2].totals.score)

        assertEquals(WindowStats(null, null), windowStats(Plan(habit), log, today, window = 0))
        assertThrows(IllegalArgumentException::class.java) { windowStats(Plan(habit), log, today, window = -1) }
        assertThrows(IllegalArgumentException::class.java) { oneDecimal(numerator = -1L, denominator = 1L) }
        assertThrows(IllegalArgumentException::class.java) { oneDecimal(numerator = 1L, denominator = 0L) }
    }
}
