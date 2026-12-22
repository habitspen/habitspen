package com.habitspen.core.domain.scoring

import com.habitspen.core.model.FIRST_DAY
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.LAST_DAY
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.weekdayIndex
import com.habitspen.core.testing.MutableClock
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Verifies epoch-day weekday calculation across all 36,890 days in `[FIRST_DAY, LAST_DAY]` and
 * across time zones including `Pacific/Apia`'s skipped day `2011-12-30` (SH-13, SH-17, 03b §1, §5).
 */
public class DayNumbersTest {

    @Test
    public fun `weekdayOfEpochDay matches LocalDate weekdayIndex for all 36890 days in bounds`() {
        var day = FIRST_DAY
        var count = 0
        while (!day.isAfter(LAST_DAY)) {
            val epochDay = day.toDayNumber()
            assertEquals(day.weekdayIndex, weekdayOfEpochDay(epochDay), "Mismatch on $day")
            count++
            day = day.plusDays(1)
        }
        assertEquals(36_890, count)
    }

    @Test
    public fun `calendar days and schedules stay identical across UTC, Apia, Kiritimati, and New York`() {
        val zones = listOf(
            ZoneId.of("UTC"),
            ZoneId.of("Pacific/Apia"),
            ZoneId.of("Pacific/Kiritimati"),
            ZoneId.of("America/New_York"),
        )
        val samoaSkippedDay = LocalDate.of(2011, 12, 30)
        val fridaysOnly = Plan(
            Habit(
                id = HabitId("friday"),
                name = "Friday",
                kind = HabitKind.CHECK,
                startDate = FIRST_DAY,
                schedule = listOf(ScheduleSegment(FIRST_DAY, WeekdayMask.of(DayOfWeek.FRIDAY))),
            ),
        )
        val saturdaysOnly = Plan(
            Habit(
                id = HabitId("saturday"),
                name = "Saturday",
                kind = HabitKind.CHECK,
                startDate = FIRST_DAY,
                schedule = listOf(ScheduleSegment(FIRST_DAY, WeekdayMask.of(DayOfWeek.SATURDAY))),
            ),
        )

        // 2011-12-30 did not exist on clocks in Pacific/Apia, yet the calendar day is still Friday (index 4).
        assertEquals(DayOfWeek.FRIDAY.ordinal, weekdayOfEpochDay(samoaSkippedDay.toDayNumber()))
        assertTrue(fridaysOnly.isScheduled(samoaSkippedDay))
        assertFalse(saturdaysOnly.isScheduled(samoaSkippedDay))

        val probeDays = listOf(
            FIRST_DAY,
            samoaSkippedDay,
            LocalDate.of(2026, 3, 29),
            LocalDate.of(2026, 10, 25),
            LocalDate.of(2028, 2, 29),
            LAST_DAY,
        )
        for (zone in zones) {
            for (probe in probeDays) {
                val clock = MutableClock(date = probe, time = LocalTime.NOON, zone = zone)
                val todayInZone = LocalDate.now(clock)
                assertEquals(probe.weekdayIndex, weekdayOfEpochDay(probe.toDayNumber()), "$zone on $probe")
                assertEquals(
                    todayInZone.weekdayIndex,
                    weekdayOfEpochDay(todayInZone.toDayNumber()),
                    "$zone clock on $probe",
                )
                assertEquals(
                    probe.dayOfWeek == DayOfWeek.FRIDAY,
                    fridaysOnly.isScheduled(probe),
                    "$zone Friday check on $probe",
                )
            }
        }
    }
}
