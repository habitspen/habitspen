package com.habitspen.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test

/** The Journal's and Stats' dates: always with the month, and the year when it isn't this one (SH-13). */
public class DayLabelsTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 8)

    @Test
    public fun `a journal day names today, yesterday and the weekday`() {
        assertEquals("Today, 8 Dec", journalDayLabel(day = today, today = today))
        assertEquals("Yesterday, 7 Dec", journalDayLabel(day = today.minusDays(1), today = today))
        assertEquals("Sunday, 6 Dec", journalDayLabel(day = today.minusDays(2), today = today))
        assertEquals("Monday, 8 Dec 2025", journalDayLabel(day = today.minusYears(1), today = today))
        assertEquals("Friday, 1 Jan 2027", journalDayLabel(day = LocalDate.of(2027, 1, 1), today = today))
    }

    @Test
    public fun `yesterday across the new year carries its year`() {
        val newYear = LocalDate.of(2027, 1, 1)
        assertEquals("Yesterday, 31 Dec 2026", journalDayLabel(day = newYear.minusDays(1), today = newYear))
        assertEquals("Yesterday, 31 Dec 2026", longDateLabel(day = newYear.minusDays(1), today = newYear))
    }

    @Test
    public fun `a long date uses the short weekday`() {
        val november = LocalDate.of(2026, 11, 25)
        assertEquals("Today, 25 Nov", longDateLabel(day = november, today = november))
        assertEquals("Yesterday, 24 Nov", longDateLabel(day = november.minusDays(1), today = november))
        assertEquals("Thu, 5 Nov", longDateLabel(day = LocalDate.of(2026, 11, 5), today = november))
        assertEquals("Wed, 5 Nov 2025", longDateLabel(day = LocalDate.of(2025, 11, 5), today = november))
    }

    @Test
    public fun `an entry's time is padded only where the sheet shows it`() {
        val clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
        val morning = Instant.parse("2026-12-08T09:04:00Z")
        assertEquals("9:04", entryTime(morning, clock, padded = false))
        assertEquals("09:04", entryTime(morning, clock, padded = true))
        val karachi = Clock.fixed(Instant.EPOCH, ZoneId.of("Asia/Karachi"))
        assertEquals("14:04", entryTime(morning, karachi, padded = false))
    }
}
