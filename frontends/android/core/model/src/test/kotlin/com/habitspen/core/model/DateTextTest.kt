package com.habitspen.core.model

import com.habitspen.core.testing.MutableClock
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.Test

/**
 * Verifies every fixed-English date text formatter against Flutter parity examples (SH-13, stage-a.md §2.5).
 */
public class DateTextTest {

    @Test
    public fun `stage-a section 2-5 examples match verbatim`() {
        val today2026 = LocalDate.of(2026, 12, 22)

        assertEquals("14 Jan 2027", dayMonthYear(LocalDate.of(2027, 1, 14)))
        assertEquals("5 Nov", dayMonth(LocalDate.of(2026, 11, 5)))
        assertEquals("25 November 2026", dayMonthYearLong(LocalDate.of(2026, 11, 25)))
        assertEquals("November 2026", monthYear(YearMonth.of(2026, 11)))
        assertEquals("Nov 15", monthDay(LocalDate.of(2026, 11, 15)))
        assertEquals("Nov 15, 2025", monthDay(LocalDate.of(2025, 11, 15), withYear = true))
        assertEquals("Sunday, November 15", weekdayMonthDay(day = LocalDate.of(2026, 11, 15), today = today2026))
        assertEquals(
            "Saturday, November 15, 2025",
            weekdayMonthDay(day = LocalDate.of(2025, 11, 15), today = today2026),
        )
        assertEquals(
            "Sunday, November 15, 2026",
            weekdayMonthDay(day = LocalDate.of(2026, 11, 15), today = LocalDate.of(2027, 1, 1)),
        )

        assertEquals(
            "Nov 9 \u2013 Nov 15",
            weekRange(first = LocalDate.of(2026, 11, 9), last = LocalDate.of(2026, 11, 15), today = today2026),
        )
        assertEquals(
            "Nov 9 \u2013 Nov 15, 2025",
            weekRange(first = LocalDate.of(2025, 11, 9), last = LocalDate.of(2025, 11, 15), today = today2026),
        )
        assertEquals(
            "Dec 29, 2025 \u2013 Jan 4, 2026",
            weekRange(first = LocalDate.of(2025, 12, 29), last = LocalDate.of(2026, 1, 4), today = today2026),
        )
    }

    @Test
    public fun `every month and weekday name matches fixed English lists`() {
        assertEquals(
            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
            WEEKDAY_SHORT,
        )
        assertEquals(
            listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"),
            WEEKDAY_LONG,
        )
        assertEquals(
            listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
            MONTH_SHORT,
        )
        assertEquals(
            listOf(
                "January",
                "February",
                "March",
                "April",
                "May",
                "June",
                "July",
                "August",
                "September",
                "October",
                "November",
                "December",
            ),
            MONTH_LONG,
        )

        val monday = LocalDate.of(2026, 12, 21)
        for (i in 0..6) {
            val day = monday.plusDays(i.toLong())
            assertEquals("${WEEKDAY_LONG[i]}, December ${day.dayOfMonth}", weekdayMonthDay(day = day, today = monday))
        }
        for (month in 1..12) {
            val day = LocalDate.of(2026, month, 1)
            assertEquals("1 ${MONTH_SHORT[month - 1]}", dayMonth(day))
            assertEquals("${MONTH_LONG[month - 1]} 2026", monthYear(YearMonth.of(2026, month)))
        }
    }

    @Test
    public fun `leap day 29 Feb 2028 and year boundary 31 Dec to 1 Jan format accurately`() {
        val leapDay = LocalDate.of(2028, 2, 29)
        assertEquals("29 Feb 2028", dayMonthYear(leapDay))
        assertEquals("29 February 2028", dayMonthYearLong(leapDay))
        assertEquals("Tuesday, February 29", weekdayMonthDay(day = leapDay, today = leapDay))
        assertEquals(
            "Tuesday, February 29, 2028",
            weekdayMonthDay(day = leapDay, today = LocalDate.of(2026, 12, 22)),
        )

        val dec31 = LocalDate.of(2026, 12, 31)
        val jan1 = LocalDate.of(2027, 1, 1)
        assertEquals("Thursday, December 31", weekdayMonthDay(day = dec31, today = dec31))
        assertEquals("Friday, January 1, 2027", weekdayMonthDay(day = jan1, today = dec31))
        assertEquals("Thursday, December 31, 2026", weekdayMonthDay(day = dec31, today = jan1))
        assertEquals("Dec 31, 2026 \u2013 Jan 1, 2027", weekRange(first = dec31, last = jan1, today = dec31))
    }

    @Test
    public fun `dateTimeShort respects same year, other year, and two time zones`() {
        val utc = ZoneId.of("UTC")
        val clock = MutableClock(Instant.parse("2026-12-22T12:00:00Z"), utc)
        assertEquals("Nov 19, 14:05", dateTimeShort(Instant.parse("2026-11-19T14:05:00Z"), clock))
        assertEquals("Nov 19, 2025, 14:05", dateTimeShort(Instant.parse("2025-11-19T14:05:00Z"), clock))

        val crossYearMoment = Instant.parse("2026-12-31T20:05:00Z")
        val newYorkClock = MutableClock(Instant.parse("2026-12-22T12:00:00Z"), ZoneId.of("America/New_York"))
        val tokyoClock = MutableClock(Instant.parse("2026-12-22T12:00:00Z"), ZoneId.of("Asia/Tokyo"))

        assertEquals("Dec 31, 15:05", dateTimeShort(crossYearMoment, newYorkClock))
        assertEquals("Jan 1, 2027, 05:05", dateTimeShort(crossYearMoment, tokyoClock))
    }
}
