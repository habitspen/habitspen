package com.habitspen.feature.stats.figures

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.scoring.DayTotals
import com.habitspen.core.domain.scoring.HabitStats
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import java.time.LocalDate

private const val WEEK = 7
private const val MONTH = 30

/** Today's score, and how many of the habits due are done. */
@Immutable
internal data class TodayFigure(val score: Int? = null, val complete: Int = 0, val due: Int = 0)

/** The longest streak that is running, and whose it is. */
@Immutable
internal data class LongestStreak(val days: Int, val name: String)

/** The four tiles of Stats (S-01). The averages leave out today and days without a score. */
@Immutable
internal data class StatsTiles(
    val today: TodayFigure = TodayFigure(),
    val week: Int? = null,
    /** This week's average less the one before; null when either week has no score. */
    val weekChange: Int? = null,
    val month: Int? = null,
    val longest: LongestStreak? = null,
)

/**
 * The tiles as of [today]. [totals] holds at least the 30 days before it and today; [habits] come in
 * Habit order, which decides between two equal streaks.
 */
internal fun statsTiles(
    totals: Map<LocalDate, DayTotals>,
    habits: List<Habit>,
    stats: Map<HabitId, HabitStats>,
    today: LocalDate,
): StatsTiles {
    fun average(startAgo: Int, days: Int): Int? =
        avgRounded((startAgo until startAgo + days).map { totals[today.minusDays(it.toLong())]?.score })

    val week = average(startAgo = 1, days = WEEK)
    val before = average(startAgo = 1 + WEEK, days = WEEK)
    val now = totals[today]
    return StatsTiles(
        today = TodayFigure(
            score = now?.score?.let(::shownPercent),
            complete = now?.complete ?: 0,
            due = now?.due ?: 0,
        ),
        week = week,
        weekChange = if (week != null && before != null) week - before else null,
        month = average(startAgo = 1, days = MONTH),
        longest = longestStreak(habits, stats),
    )
}

private fun longestStreak(habits: List<Habit>, stats: Map<HabitId, HabitStats>): LongestStreak? {
    var longest: LongestStreak? = null
    for (habit in habits) {
        val days = stats[habit.id]?.streaks?.current ?: 0
        if (!habit.isArchived && days > (longest?.days ?: 0)) longest = LongestStreak(days, habit.name)
    }
    return longest
}
