package com.habitspen.core.model

import com.habitspen.core.testing.MutableClock
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test

/** The words of today's app for a moment in the past (ST-05, ST-06, ST-07). */
public class TimeAgoTest {

    private val clock = MutableClock(date = LocalDate.of(2026, 12, 25), time = LocalTime.NOON)

    private fun ago(seconds: Long): String = timeAgo(clock.instant() - Duration.ofSeconds(seconds), clock)

    @Test
    public fun `the first minute and a half is just now`() {
        assertEquals("just now", ago(0))
        assertEquals("just now", ago(89))
        assertEquals("2 minutes ago", ago(90))
        // A moment ahead of the phone's clock reads the same.
        assertEquals("just now", ago(-30))
    }

    @Test
    public fun `minutes, hours and days are rounded as today`() {
        assertEquals("5 minutes ago", ago(5 * 60 + 29))
        assertEquals("59 minutes ago", ago(59 * 60))
        assertEquals("1 hour ago", ago(60 * 60))
        assertEquals("1 hour ago", ago(89 * 60))
        assertEquals("2 hours ago", ago(90 * 60))
        assertEquals("23 hours ago", ago(23 * 3600))
        assertEquals("yesterday", ago(24 * 3600))
        assertEquals("yesterday", ago(35 * 3600))
        assertEquals("2 days ago", ago(36 * 3600))
        assertEquals("30 days ago", ago(30L * 24 * 3600))
    }
}
