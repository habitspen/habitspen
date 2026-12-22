package com.habitspen.core.domain.scoring

import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Verifies [perfectRunBefore], [perfectStreakOn], and [earliestDataDay], porting Flutter's
 * `repository_test.dart` checks including the 3,660-day history cap and non-perfect `100.0` days
 * (SH-17, T-18, 03b §2.5, §5).
 */
public class PerfectRunTest {

    @Test
    public fun `perfectRunBefore counts exact 100 percent days and skips nothing-due days`() {
        val mon = LocalDate.of(2026, 3, 2)
        val tue = LocalDate.of(2026, 3, 3)
        val thu = LocalDate.of(2026, 3, 5)
        val fri = LocalDate.of(2026, 3, 6)

        // Due Mon, Tue, Thu (skip Wed: bit 2 off -> 127 xor 4 = 123).
        val read = Habit(
            id = HabitId("read"),
            name = "Read",
            kind = HabitKind.CHECK,
            startDate = mon,
            schedule = listOf(ScheduleSegment(mon, WeekdayMask(123))),
        )
        val fullLog = HabitLog.of(mapOf(mon to 100, tue to 100, thu to 100))
        assertEquals(3, perfectRunBefore(fri, listOf(read), mapOf(read.id to fullLog)))

        // Breaking 2026-03-03 leaves only 2026-03-05.
        val brokenLog = fullLog.with(day = tue, value = null)
        assertEquals(1, perfectRunBefore(fri, listOf(read), mapOf(read.id to brokenLog)))
    }

    @Test
    public fun `perfectRunBefore caps history at MAX_HISTORY_DAYS (3660)`() {
        assertEquals(3660, MAX_HISTORY_DAYS)
        val today = LocalDate.of(2026, 11, 26)
        val habit = Habit(
            id = HabitId("walk"),
            name = "Walk",
            kind = HabitKind.CHECK,
            importance = Importance.LOW,
            startDate = LocalDate.of(2010, 1, 1),
            schedule = listOf(ScheduleSegment(LocalDate.of(2010, 1, 1), WeekdayMask.EVERY_DAY)),
        )
        val floor = today.minusDays(MAX_HISTORY_DAYS.toLong())
        val byDay = HashMap<LocalDate, Int>(MAX_HISTORY_DAYS + 10)
        var d = floor.minusDays(5)
        val yesterday = today.minusDays(1)
        while (!d.isAfter(yesterday)) {
            byDay[d] = 100
            d = d.plusDays(1)
        }
        val logs = mapOf(habit.id to HabitLog.of(byDay))
        assertEquals(MAX_HISTORY_DAYS, perfectRunBefore(today, listOf(habit), logs))
    }

    @Test
    public fun `day rounded to 100_0 with one habit at 99 is not perfect`() {
        val day = LocalDate.of(2026, 3, 2)
        val nextDay = day.plusDays(1)
        val habits = List(300) { i ->
            Habit(
                id = HabitId("h$i"),
                name = "H$i",
                kind = HabitKind.PERCENT,
                importance = Importance.HIGH,
                startDate = day,
                schedule = listOf(ScheduleSegment(day, WeekdayMask.EVERY_DAY)),
            )
        }
        val logs = habits.associateIndexedLogs(day) { i -> if (i == 299) 99 else 100 }

        val view = dayView(day, habits, logs, emptySet())
        assertEquals(100.0, view.totals.score)
        assertEquals(300, view.totals.due)
        assertEquals(300, view.totals.done)
        assertEquals(299, view.totals.complete)
        assertFalse(view.totals.isPerfect)
        assertEquals(0, perfectStreakOn(view, runBefore = 7))
        assertEquals(0, perfectRunBefore(nextDay, habits, logs))
    }

    @Test
    public fun `perfectRunBefore, perfectStreakOn, and earliestDataDay handle empty and boundary cases`() {
        val today = LocalDate.of(2026, 3, 10)
        assertEquals(0, perfectRunBefore(today, emptyList(), emptyMap()))
        assertEquals(today, earliestDataDay(emptyList(), emptyMap(), today))

        val startsToday = Habit(
            id = HabitId("new"),
            name = "New",
            kind = HabitKind.CHECK,
            startDate = today,
            schedule = listOf(ScheduleSegment(today, WeekdayMask.EVERY_DAY)),
        )
        assertEquals(0, perfectRunBefore(today, listOf(startsToday), emptyMap()))

        val futureHabit = startsToday.copy(id = HabitId("future"), startDate = today.plusDays(5))
        assertEquals(today, earliestDataDay(listOf(futureHabit), emptyMap(), today))
        val backdatedLog = HabitLog.of(mapOf(today.minusDays(3) to 100))
        assertEquals(
            today.minusDays(3),
            earliestDataDay(listOf(futureHabit), mapOf(futureHabit.id to backdatedLog), today),
        )

        val emptyView = dayView(today, emptyList(), emptyMap(), emptySet())
        val perfectView = dayView(
            day = today,
            habits = listOf(startsToday),
            logs = mapOf(startsToday.id to HabitLog.of(mapOf(today to 100))),
            withNote = emptySet(),
        )
        val imperfectView = dayView(today, listOf(startsToday), emptyMap(), emptySet())

        assertTrue(perfectView.totals.isPerfect)
        assertEquals(4, perfectStreakOn(null, runBefore = 4))
        assertEquals(4, perfectStreakOn(emptyView, runBefore = 4))
        assertEquals(5, perfectStreakOn(perfectView, runBefore = 4))
        assertEquals(0, perfectStreakOn(imperfectView, runBefore = 4))
    }

    private fun List<Habit>.associateIndexedLogs(day: LocalDate, valueFor: (Int) -> Int): Map<HabitId, HabitLog> =
        mapIndexed { index, habit -> habit.id to HabitLog.of(mapOf(day to valueFor(index))) }.toMap()
}
