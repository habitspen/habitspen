package com.habitspen.core.domain.scoring

import com.habitspen.core.domain.limits.MAX_SCHEDULE_SEGMENTS
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.normalizeSchedule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import java.time.LocalDate
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Verifies [shortenSchedule] never changes any due day or daily score across 1,000 seeded schedules
 * of 61–200 segments (SH-17, K7, C8, 03b §2.3, §5).
 */
public class ShortenScheduleTest {

    @Test
    public fun `1000 seeded schedules of 61 to 200 parts never change a due day or score`() {
        val rng = Random(20261222L)
        val masks = intArrayOf(1, 2, 3, 21, 31, 96, 127)
        val steps = intArrayOf(1, 1, 2, 3, 7, 9)
        var shortenedCount = 0
        var refusedCount = 0

        repeat(1_000) { caseIndex ->
            val start = LocalDate.of(2024, 1, 1).plusDays(rng.nextInt(60).toLong())
            var day = start.minusDays(rng.nextInt(5).toLong())
            val segmentCount = 61 + rng.nextInt(140)
            val raw = ArrayList<ScheduleSegment>(segmentCount)
            repeat(segmentCount) {
                raw.add(ScheduleSegment(day, WeekdayMask(masks[rng.nextInt(masks.size)])))
                day = day.plusDays(steps[rng.nextInt(steps.size)].toLong())
            }

            val shortened = shortenSchedule(raw, start)
            if (shortened == null) {
                refusedCount++
            } else {
                shortenedCount++
                assertTrue(shortened.size <= MAX_SCHEDULE_SEGMENTS, "Case #$caseIndex exceeded 60 segments")
                val beforeHabit = Habit(
                    id = HabitId("h"),
                    name = "Test",
                    kind = HabitKind.CHECK,
                    importance = Importance.HIGH,
                    startDate = start,
                    schedule = normalizeSchedule(raw),
                )
                val afterHabit = beforeHabit.copy(schedule = normalizeSchedule(shortened))
                val beforePlan = Plan(beforeHabit)
                val afterPlan = Plan(afterHabit)
                val lastCheck = raw.last().start.plusDays(14)

                var probe = start.minusDays(2)
                while (!probe.isAfter(lastCheck)) {
                    val beforeDue = beforePlan.isScheduled(probe)
                    val afterDue = afterPlan.isScheduled(probe)
                    assertEquals(beforeDue, afterDue, "Due mismatch on $probe in case #$caseIndex")

                    val beforeScore = dayView(probe, listOf(beforeHabit), emptyMap(), emptySet()).totals.score
                    val afterScore = dayView(probe, listOf(afterHabit), emptyMap(), emptySet()).totals.score
                    assertEquals(beforeScore, afterScore, "Score mismatch on $probe in case #$caseIndex")
                    probe = probe.plusDays(1)
                }
            }
        }

        assertTrue(shortenedCount > 100, "Expected many shortenable schedules, got $shortenedCount")
        assertTrue(refusedCount > 100, "Expected many non-shortenable schedules, got $refusedCount")
    }

    @Test
    public fun `shortenSchedule handles edge inputs cleanly`() {
        val base = LocalDate.of(2026, 1, 5)
        val short = listOf(
            ScheduleSegment(base, WeekdayMask.EVERY_DAY),
            ScheduleSegment(base.plusDays(1), WeekdayMask.EVERY_DAY),
        )
        // Already <= maxSegments: returned untouched.
        assertEquals(short, shortenSchedule(short, base))

        // Duplicate start dates collapse before counting; segments before startDate collapse to the last one.
        val withDuplicates = listOf(
            ScheduleSegment(base.minusDays(10), WeekdayMask(1)),
            ScheduleSegment(base.minusDays(5), WeekdayMask(2)),
            ScheduleSegment(base, WeekdayMask(4)),
            ScheduleSegment(base, WeekdayMask(8)),
            ScheduleSegment(base.plusDays(7), WeekdayMask(16)),
        )
        val result = assertNotNull(shortenSchedule(withDuplicates, base, maxSegments = 2))
        assertEquals(
            listOf(
                ScheduleSegment(base, WeekdayMask(8)),
                ScheduleSegment(base.plusDays(7), WeekdayMask(16)),
            ),
            result,
        )

        // All segments after startDate with distinct 7-day spans cannot shorten below their count.
        val afterStart = listOf(
            ScheduleSegment(base.plusDays(7), WeekdayMask(1)),
            ScheduleSegment(base.plusDays(14), WeekdayMask(2)),
            ScheduleSegment(base.plusDays(21), WeekdayMask(4)),
        )
        assertNull(shortenSchedule(afterStart, base, maxSegments = 2))
    }
}
