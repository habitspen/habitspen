package com.habitspen.feature.stats

import org.junit.jupiter.api.Test
import java.time.YearMonth
import kotlin.test.assertEquals

/** Months of history the walking test goes back through: more than are ever kept. */
private const val WALKED = 20L

/** Which months the Stats calendar holds (S-02; stage-c.md §7: 16 kept at most). */
class StatsCalendarTest {

    @Test
    fun `of a long history only the shown month and its neighbours are held`() = onStatsTab {
        add(name = "Read", ago = 1_000)
        val last = YearMonth.from(TODAY)

        assertEquals(expected = YearMonth.from(TODAY.minusDays(1_000)), actual = shown.calendar.first)
        assertEquals(expected = listOf(last.minusMonths(1), last), actual = shown.calendar.months.map { it.month })

        for (back in 1..WALKED) {
            send(StatsEvent.ShowMonth(last.minusMonths(back)))
            val here = last.minusMonths(back)
            assertEquals(
                expected = listOf(here.minusMonths(1), here, here.plusMonths(1)),
                actual = shown.calendar.months.map { it.month },
            )
        }
    }
}
