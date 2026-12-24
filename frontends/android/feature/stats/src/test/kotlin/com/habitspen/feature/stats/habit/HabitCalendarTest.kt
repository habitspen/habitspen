package com.habitspen.feature.stats.habit

import com.habitspen.core.domain.scoring.HabitLog
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals

private val START: LocalDate = LocalDate.of(2026, 11, 9)

/** What each day of a habit's calendar is (`stage-c-screens.md §4.3`; H-03). */
class HabitCalendarTest {

    private fun habit(kind: HabitKind = HabitKind.CHECK, weekdays: WeekdayMask = WeekdayMask.EVERY_DAY) = Habit(
        id = HabitId("h"),
        name = "h",
        kind = kind,
        startDate = START,
        schedule = listOf(ScheduleSegment(START, weekdays)),
    )

    private fun days(habit: Habit, logged: Map<LocalDate, Int> = emptyMap()) =
        HabitDays(habit = habit, log = HabitLog.of(logged), notes = emptyMap(), today = NOW)

    private fun statusOn(day: LocalDate, value: Int? = null, kind: HabitKind = HabitKind.CHECK): HabitDayStatus {
        val logged = if (value == null) emptyMap() else mapOf(day to value)
        return days(habit(kind), logged).day(day).status
    }

    @Test
    fun `a logged day says how it went`() {
        val day = NOW.minusDays(2)

        assertEquals(expected = HabitDayStatus.DONE, actual = statusOn(day, value = 100))
        assertEquals(expected = HabitDayStatus.CLEAN, actual = statusOn(day, value = 100, kind = HabitKind.AVOID))
        assertEquals(expected = HabitDayStatus.PARTIAL, actual = statusOn(day, value = 65, kind = HabitKind.PERCENT))
        assertEquals(expected = HabitDayStatus.SLIPPED, actual = statusOn(day, value = 0, kind = HabitKind.AVOID))
        assertEquals(expected = HabitDayStatus.NOT_DONE, actual = statusOn(day, value = 0))
    }

    @Test
    fun `a day without a record is missed, due today, not due or out of reach`() {
        assertEquals(expected = HabitDayStatus.MISSED, actual = statusOn(NOW.minusDays(1)))
        assertEquals(expected = HabitDayStatus.DUE_TODAY, actual = statusOn(NOW))
        assertEquals(expected = HabitDayStatus.FUTURE, actual = statusOn(NOW.plusDays(1)))
        assertEquals(expected = HabitDayStatus.BEFORE, actual = statusOn(START.minusDays(1)))
        val mondays = days(habit(weekdays = WeekdayMask.of(DayOfWeek.MONDAY)))
        assertEquals(expected = HabitDayStatus.NOT_DUE, actual = mondays.day(LocalDate.of(2026, 11, 17)).status)
    }

    @Test
    fun `a day logged before the start date moves the first day back`() {
        val early = days(habit(), mapOf(START.minusDays(3) to 100))

        assertEquals(expected = START.minusDays(3), actual = early.first)
        // Nothing was due before the start date, so the days between are not missed.
        assertEquals(expected = HabitDayStatus.NOT_DUE, actual = early.day(START.minusDays(2)).status)
    }

    @Test
    fun `a logged day counts as due, and today only once it is logged`() {
        val mondays = habit(weekdays = WeekdayMask.of(DayOfWeek.MONDAY))
        // Mondays 9, 16 and 23 are due; a Tuesday is logged as well.
        val logged = mapOf(START to 100, LocalDate.of(2026, 11, 17) to 100)

        val month = days(mondays, logged).month(YearMonth.of(2026, 11))

        assertEquals(expected = 4, actual = month.due)
        assertEquals(expected = 2, actual = month.done)
    }

    @Test
    fun `today not logged yet is not counted`() {
        val month = days(habit()).month(YearMonth.of(2026, 11))

        assertEquals(expected = 16, actual = month.due)
    }
}
