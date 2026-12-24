package com.habitspen.feature.stats

import com.habitspen.core.data.StoreState
import com.habitspen.feature.stats.figures.StatsRange
import org.junit.jupiter.api.Test
import java.time.LocalTime
import java.time.YearMonth
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the Stats tab keeps and when its figures change (S-01..S-05). */
class StatsViewModelTest {

    @Test
    fun `without a habit there is nothing to show`() = onStatsTab {
        assertEquals(expected = StatsUiState.Empty(TODAY), actual = model.state.value)
    }

    @Test
    fun `on the first day there are tiles for today and no trend yet`() = onStatsTab {
        add("Read", ago = 0)

        assertEquals(expected = 1, actual = shown.tiles.today.due)
        assertNull(shown.tiles.week)
        assertTrue(shown.trend.all { it.score == null })
    }

    @Test
    fun `the range is kept and changes the trend`() = onStatsTab {
        add("Read", ago = 3)

        send(StatsEvent.PickRange(StatsRange.QUARTER))

        assertEquals(expected = 90, actual = shown.trend.size)
        assertEquals(expected = "QUARTER", actual = saved.get<String>("stats_range"))
    }

    @Test
    fun `a picked day lets go on a second tap and with another month`() = onStatsTab {
        add("Read", ago = 40)
        send(StatsEvent.PickDay(TODAY))
        assertEquals(expected = TODAY, actual = shown.calendar.picked?.day)

        send(StatsEvent.PickDay(TODAY))
        assertNull(shown.calendar.picked)

        send(StatsEvent.PickDay(TODAY))
        send(StatsEvent.ShowMonth(YearMonth.from(TODAY).minusMonths(1)))

        assertNull(shown.calendar.picked)
        assertEquals(expected = YearMonth.of(2026, 10), actual = shown.calendar.shown)
    }

    @Test
    fun `the current month moves on at midnight on the 1st`() = onStatsTab {
        add("Read", ago = 3)
        send(StatsEvent.ShowMonth(YearMonth.from(TODAY)))
        val first = TODAY.plusMonths(1).withDayOfMonth(1)

        clock.setDateTime(first, LocalTime.MIDNIGHT)
        tick()

        assertEquals(expected = YearMonth.of(2026, 12), actual = shown.calendar.shown)
        assertEquals(expected = first, actual = shown.through)
    }

    @Test
    fun `with every habit archived no line is left for any`() = onStatsTab {
        add("Read", ago = 3)

        val habit = (store.state.value as StoreState.Ready).snapshot.habits.single()
        store.habits.archive(id = habit.id, today = TODAY)
        settle()

        assertContentEquals(expected = emptyList(), actual = shown.completion)
    }

    @Test
    fun `out of view nothing is worked out`() = onStatsTab {
        add("Read", ago = 3)
        send(StatsEvent.InView(false))

        add("Walk", ago = 3)

        assertEquals(expected = 1, actual = shown.completion.size)
    }
}
