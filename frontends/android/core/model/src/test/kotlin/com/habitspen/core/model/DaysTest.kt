package com.habitspen.core.model

import com.habitspen.core.testing.MutableClock
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies day bounds, weekday indexing, wire parsing, DST arithmetic, and clock rules (SH-13, 03 §4, §8).
 */
public class DaysTest {

    @Test
    public fun `day bounds include 2000-01-01 through 2100-12-31 only`() {
        assertEquals(LocalDate.of(2000, 1, 1), FIRST_DAY)
        assertEquals(LocalDate.of(2100, 12, 31), LAST_DAY)
        assertTrue(FIRST_DAY.isInDayBounds())
        assertTrue(LAST_DAY.isInDayBounds())
        assertFalse(FIRST_DAY.minusDays(1).isInDayBounds())
        assertFalse(LAST_DAY.plusDays(1).isInDayBounds())
    }

    @Test
    public fun `weekdayIndex is Monday 0 through Sunday 6`() {
        val monday = LocalDate.of(2026, 12, 21)
        for (offset in 0..6) {
            assertEquals(offset, monday.plusDays(offset.toLong()).weekdayIndex)
        }
    }

    @Test
    public fun `parseWireDay and parseWireTime handle valid, leap, and invalid inputs`() {
        assertEquals(LocalDate.of(2028, 2, 29), parseWireDay("2028-02-29"))
        assertNull(parseWireDay("2026-02-29"))
        assertNull(parseWireDay("2026-04-31"))
        assertNull(parseWireDay("2026-2-5"))
        assertNull(parseWireDay("not-a-date"))
        assertNull(parseWireDay(null))

        val morning = parseWireTime("07:05")
        assertEquals(LocalTime.of(7, 5), morning)
        assertEquals(425, morning?.minuteOfDay)
        assertEquals("07:05", morning?.toWireTime())
        assertEquals("23:59", LocalTime.of(23, 59, 45).toWireTime())
        assertEquals(0, parseWireTime("00:00")?.minuteOfDay)
        assertNull(parseWireTime("24:00"))
        assertNull(parseWireTime("12:60"))
        assertNull(parseWireTime("7:05"))
        assertNull(parseWireTime(null))
    }

    @Test
    public fun `calendar arithmetic across European DST Sundays stays exact`() {
        val berlin = ZoneId.of("Europe/Berlin")
        val springForward = LocalDate.of(2026, 3, 29)
        val fallBack = LocalDate.of(2026, 10, 25)

        val springClock = MutableClock(springForward, LocalTime.of(1, 30), berlin)
        assertEquals(springForward, LocalDate.now(springClock))
        assertEquals(LocalDate.of(2026, 3, 30), springForward.plusDays(1))
        springClock.advanceDays(1)
        assertEquals(LocalDate.of(2026, 3, 30), LocalDate.now(springClock))

        val fallClock = MutableClock(fallBack, LocalTime.of(2, 30), berlin)
        assertEquals(fallBack, LocalDate.now(fallClock))
        assertEquals(LocalDate.of(2026, 10, 26), fallBack.plusDays(1))
        fallClock.advanceDays(1)
        assertEquals(LocalDate.of(2026, 10, 26), LocalDate.now(fallClock))
    }

    @Test
    public fun `MutableClock crosses midnight and time zones cleanly`() {
        val clock = MutableClock(
            date = LocalDate.of(2026, 12, 31),
            time = LocalTime.of(23, 59),
            zone = ZoneOffset.UTC,
        )
        assertEquals(LocalDate.of(2026, 12, 31), LocalDate.now(clock))

        clock.advance(Duration.ofMinutes(2))
        assertEquals(LocalDate.of(2027, 1, 1), LocalDate.now(clock))

        clock.setInstant(Instant.parse("2026-12-22T22:00:00Z"))
        clock.setZone(ZoneId.of("America/New_York"))
        assertEquals(LocalDate.of(2026, 12, 22), LocalDate.now(clock))

        clock.setZone(ZoneId.of("Asia/Tokyo"))
        assertEquals(LocalDate.of(2026, 12, 23), LocalDate.now(clock))
    }

    @Test
    public fun `SystemZoneClock exposes real instant, millis, and zone`() {
        assertNotNull(SystemZoneClock.zone)
        assertTrue(SystemZoneClock.millis() > 0L)
        assertTrue(SystemZoneClock.instant().toEpochMilli() > 0L)
        assertEquals(ZoneOffset.UTC, SystemZoneClock.withZone(ZoneOffset.UTC).zone)
    }
}
