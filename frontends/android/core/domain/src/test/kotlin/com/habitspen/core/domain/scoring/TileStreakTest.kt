package com.habitspen.core.domain.scoring

import com.habitspen.core.model.HabitKind
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test

/**
 * Verifies [tileStreak] and [streakBefore] for every [HabitKind] across unlogged, 0, 40, and 100
 * (SH-17, T-07, 03b §2.5, §5).
 */
public class TileStreakTest {

    @Test
    public fun `tileStreak matches table for every kind and value`() {
        val before = 5
        val unlitBefore = TileStreak(count = before, lit = false)
        val litNext = TileStreak(count = before + 1, lit = true)
        val unlitZero = TileStreak(count = 0, lit = false)

        // Check-off: 100 -> lit (before + 1); anything else -> unlit (before)
        assertEquals(unlitBefore, tileStreak(HabitKind.CHECK, streakBefore = before, value = null))
        assertEquals(unlitBefore, tileStreak(HabitKind.CHECK, streakBefore = before, value = 0))
        assertEquals(unlitBefore, tileStreak(HabitKind.CHECK, streakBefore = before, value = 40))
        assertEquals(litNext, tileStreak(HabitKind.CHECK, streakBefore = before, value = 100))

        // Percentage: > 0 -> lit (before + 1); null or 0 -> unlit (before)
        assertEquals(unlitBefore, tileStreak(HabitKind.PERCENT, streakBefore = before, value = null))
        assertEquals(unlitBefore, tileStreak(HabitKind.PERCENT, streakBefore = before, value = 0))
        assertEquals(litNext, tileStreak(HabitKind.PERCENT, streakBefore = before, value = 40))
        assertEquals(litNext, tileStreak(HabitKind.PERCENT, streakBefore = before, value = 100))

        // Avoid: 100 -> lit (before + 1); 0 -> unlit (0); unlogged (or partial) -> unlit (before)
        assertEquals(unlitBefore, tileStreak(HabitKind.AVOID, streakBefore = before, value = null))
        assertEquals(unlitZero, tileStreak(HabitKind.AVOID, streakBefore = before, value = 0))
        assertEquals(unlitBefore, tileStreak(HabitKind.AVOID, streakBefore = before, value = 40))
        assertEquals(litNext, tileStreak(HabitKind.AVOID, streakBefore = before, value = 100))
    }

    @Test
    public fun `streakBefore derives prior streak across every kind and value`() {
        assertEquals(4, streakBefore(HabitKind.CHECK, currentStreak = 4, value = null))
        assertEquals(0, streakBefore(HabitKind.CHECK, currentStreak = 4, value = 0))
        assertEquals(0, streakBefore(HabitKind.CHECK, currentStreak = 4, value = 40))
        assertEquals(3, streakBefore(HabitKind.CHECK, currentStreak = 4, value = 100))
        assertEquals(0, streakBefore(HabitKind.CHECK, currentStreak = 0, value = 100))

        assertEquals(4, streakBefore(HabitKind.PERCENT, currentStreak = 4, value = null))
        assertEquals(0, streakBefore(HabitKind.PERCENT, currentStreak = 4, value = 0))
        assertEquals(3, streakBefore(HabitKind.PERCENT, currentStreak = 4, value = 40))
        assertEquals(3, streakBefore(HabitKind.PERCENT, currentStreak = 4, value = 100))

        assertEquals(4, streakBefore(HabitKind.AVOID, currentStreak = 4, value = null))
        assertEquals(0, streakBefore(HabitKind.AVOID, currentStreak = 4, value = 0))
        assertEquals(0, streakBefore(HabitKind.AVOID, currentStreak = 4, value = 40))
        assertEquals(3, streakBefore(HabitKind.AVOID, currentStreak = 4, value = 100))
    }
}
