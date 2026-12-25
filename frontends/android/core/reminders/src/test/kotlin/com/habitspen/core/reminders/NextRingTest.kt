package com.habitspen.core.reminders

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

private val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")
private val APIA: ZoneId = ZoneId.of("Pacific/Apia")

/** The exact moment of the next ring (stage-d-reminders.md §3.2). */
public class NextRingTest {

    private fun at(text: String, zone: ZoneId = ZoneOffset.UTC): Instant =
        LocalDateTime.parse(text).atZone(zone).toInstant()

    @Test
    public fun `it rings today only while the minute is still to come`() {
        val seven = LocalTime.of(7, 0)
        fun next(now: String) = nextRing(DayOfWeek.MONDAY, seven, ZoneOffset.UTC, after = at(now))

        assertEquals(at("2026-03-02T07:00"), next("2026-03-02T06:59:59"))
        assertEquals(at("2026-03-09T07:00"), next("2026-03-02T07:00:00"))
        assertEquals(at("2026-03-09T07:00"), next("2026-03-02T07:00:01"))
    }

    @Test
    public fun `Sunday goes over to Monday`() {
        val next = nextRing(DayOfWeek.MONDAY, LocalTime.of(0, 0), ZoneOffset.UTC, after = at("2026-03-01T23:59"))

        assertEquals(at("2026-03-02T00:00"), next)
    }

    @Test
    public fun `a time the clocks skip rings an hour later`() {
        val next = nextRing(DayOfWeek.SUNDAY, LocalTime.of(2, 30), BERLIN, after = at("2027-03-27T12:00", BERLIN))

        assertEquals(at("2027-03-28T03:30", BERLIN), next)
    }

    @Test
    public fun `a time that comes twice rings the first time only`() {
        val time = LocalTime.of(2, 30)
        val first = Instant.parse("2027-10-31T00:30:00Z")
        assertEquals(first, nextRing(DayOfWeek.SUNDAY, time, BERLIN, after = at("2027-10-30T12:00", BERLIN)))

        // It is 02:10 for the second time.
        val between = Instant.parse("2027-10-31T01:10:00Z")
        assertEquals(at("2027-11-07T02:30", BERLIN), nextRing(DayOfWeek.SUNDAY, time, BERLIN, after = between))
    }

    @Test
    public fun `the local time stays the same over a change of the clocks`() {
        val next = nextRing(DayOfWeek.MONDAY, LocalTime.of(7, 0), BERLIN, after = at("2027-03-22T08:00", BERLIN))

        assertEquals(at("2027-03-29T07:00", BERLIN), next)
    }

    @Test
    public fun `a day that a zone left out rings a day later`() {
        val next = nextRing(DayOfWeek.FRIDAY, LocalTime.of(9, 0), APIA, after = at("2011-12-29T12:00", APIA))

        assertEquals(at("2011-12-31T09:00", APIA), next)
    }
}
