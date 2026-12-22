package com.habitspen.core.testing

import org.junit.jupiter.api.Assertions.assertEquals
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

public class TestingUtilitiesTest {

    @Test
    public fun `SharedFiles reads shared and backend files in place`() {
        val icons = SharedFiles.readSharedText("habit-icons.json")
        val schemas = SharedFiles.readBackendText("schemas.py")
        assertTrue(icons.contains("habit_groups"))
        assertTrue(schemas.contains("JOURNAL_COLORS"))
    }

    @Test
    public fun `SharedFiles fails cleanly when file does not exist`() {
        assertFailsWith<IllegalStateException> {
            SharedFiles.sharedFile("does-not-exist.json")
        }
    }

    @Test
    public fun `MutableClock moves instants, zones, and calendar days deterministically`() {
        val clock = MutableClock(
            date = LocalDate.of(2026, 12, 22),
            time = LocalTime.of(23, 30),
            zone = ZoneOffset.UTC,
        )
        assertEquals(LocalDate.of(2026, 12, 22), LocalDate.now(clock))

        clock.advance(Duration.ofHours(1))
        assertEquals(LocalDate.of(2026, 12, 23), LocalDate.now(clock))

        clock.advanceDays(2)
        assertEquals(LocalDate.of(2026, 12, 25), LocalDate.now(clock))

        clock.setInstant(Instant.parse("2026-12-31T20:00:00Z"))
        clock.setZone(ZoneId.of("Asia/Tokyo"))
        assertEquals(LocalDate.of(2027, 1, 1), LocalDate.now(clock))
        assertEquals(LocalDate.of(2026, 12, 31), LocalDate.now(clock.withZone(ZoneId.of("America/New_York"))))

        clock.setDateTime(LocalDate.of(2028, 2, 29), LocalTime.of(8, 15), ZoneOffset.UTC)
        assertEquals(LocalDate.of(2028, 2, 29), LocalDate.now(clock))
        assertEquals(LocalTime.of(8, 15), LocalTime.now(clock))
    }
}
