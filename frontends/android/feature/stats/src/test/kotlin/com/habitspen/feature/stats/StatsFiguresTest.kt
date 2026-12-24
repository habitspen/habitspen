package com.habitspen.feature.stats

import com.habitspen.core.domain.scoring.HabitStats
import com.habitspen.core.domain.scoring.Streaks
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.feature.stats.figures.LongestStreak
import com.habitspen.feature.stats.figures.StatsDayKind
import com.habitspen.feature.stats.figures.StatsRange
import com.habitspen.feature.stats.figures.avgRounded
import com.habitspen.feature.stats.figures.completionRows
import com.habitspen.feature.stats.figures.shownPercent
import com.habitspen.feature.stats.figures.statsMonth
import com.habitspen.feature.stats.figures.statsTiles
import com.habitspen.feature.stats.figures.trendDays
import org.junit.jupiter.api.Test
import java.time.YearMonth
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The numbers of Stats, worked out as the Flutter app does (`stats_view.dart`; S-01..S-05). */
class StatsFiguresTest {

    private fun habit(id: String, kind: HabitKind = HabitKind.CHECK, archived: Boolean = false) = Habit(
        id = HabitId(id),
        name = id,
        kind = kind,
        startDate = FIRST_DAY,
        schedule = listOf(ScheduleSegment(FIRST_DAY, WeekdayMask.EVERY_DAY)),
        archivedOn = TODAY.takeIf { archived },
    )

    private fun stats(current: Int = 0, rate7: Double? = 10.0, rate30: Double? = 30.0, average30: Double? = 64.5) =
        HabitStats(
            streaks = Streaks(current = current, best = 12),
            rate7 = rate7,
            rate30 = rate30,
            rate90 = 90.0,
            average7 = null,
            average30 = average30,
            average90 = null,
            totalDone = 0,
        )

    @Test
    fun `halves go up, and a mean is worked out in whole numbers`() {
        assertEquals(expected = 75, actual = shownPercent(74.5))
        assertEquals(expected = 51, actual = avgRounded(listOf(50.0, 51.0)))
        assertEquals(expected = 34, actual = avgRounded(listOf(33.3, null, 33.8)))
        assertNull(avgRounded(listOf(null, null)))
    }

    @Test
    fun `the averages leave out today and unscored days`() {
        val scores = (0L..14L).associate { ago ->
            TODAY.minusDays(ago) to totals(
                when (ago) {
                    0L -> 100.0
                    3L -> null
                    in 1L..7L -> 60.0
                    else -> 40.0
                },
            )
        }

        val tiles = statsTiles(scores, emptyList(), emptyMap(), TODAY)

        assertEquals(expected = 100, actual = tiles.today.score)
        assertEquals(expected = 60, actual = tiles.week)
        assertEquals(expected = 20, actual = tiles.weekChange)
        assertEquals(expected = 49, actual = tiles.month)
    }

    @Test
    fun `without a week before there is no change to show`() {
        val tiles = statsTiles(mapOf(TODAY.minusDays(1) to totals(50.0)), emptyList(), emptyMap(), TODAY)

        assertNull(tiles.weekChange)
        assertNull(tiles.today.score)
    }

    @Test
    fun `the longest streak is the first of two equal ones, and not an archived habit's`() {
        val habits = listOf(habit("old", archived = true), habit("first"), habit("second"))
        val figures = mapOf(
            HabitId("old") to stats(current = 40),
            HabitId("first") to stats(current = 7),
            HabitId("second") to stats(current = 7),
        )

        val tiles = statsTiles(emptyMap(), habits, figures, TODAY)

        assertEquals(expected = LongestStreak(7, "first"), actual = tiles.longest)
    }

    @Test
    fun `a month knows days before the start, to come, with nothing due and scored`() {
        val scores = mapOf(
            TODAY to totals(80.0),
            TODAY.minusDays(1) to totals(null),
            TODAY.minusDays(2) to totals(40.0),
        )

        val month = statsMonth(
            month = YearMonth.from(TODAY),
            totals = scores,
            today = TODAY,
            firstDay = TODAY.minusDays(2),
        )

        val kinds = listOf(22, 23, 24, 25, 26).map { month.days[it - 1].kind }
        val expected = listOf(
            StatsDayKind.BEFORE,
            StatsDayKind.SCORED,
            StatsDayKind.NOTHING_DUE,
            StatsDayKind.SCORED,
            StatsDayKind.FUTURE,
        )
        assertContentEquals(expected = expected, actual = kinds)
        assertEquals(expected = 40, actual = month.average)
    }

    @Test
    fun `the trend ends yesterday and averages the seven days that end with each`() {
        val scores = (0L..40L).associate { TODAY.minusDays(it) to totals(if (it == 0L) 0.0 else 70.0) }

        val days = trendDays(scores, TODAY, StatsRange.WEEK.days)

        assertEquals(expected = 7, actual = days.size)
        assertEquals(expected = TODAY.minusDays(1), actual = days.last().day)
        assertEquals(expected = 70, actual = days.last().average)
    }

    @Test
    fun `a percentage habit shows its 30-day average whatever the range`() {
        val habits = listOf(habit("check"), habit("water", HabitKind.PERCENT), habit("gone", archived = true))
        val figures = habits.associate { it.id to stats() }

        val rows = completionRows(habits, figures, StatsRange.WEEK)

        assertContentEquals(expected = listOf(10, 65), actual = rows.map { it.percent })
    }
}
