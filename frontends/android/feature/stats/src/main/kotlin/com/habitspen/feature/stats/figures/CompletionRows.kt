package com.habitspen.feature.stats.figures

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.scoring.HabitStats
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind

private const val WEEK_DAYS = 7
private const val MONTH_DAYS = 30
private const val QUARTER_DAYS = 90

/** The stretch the lower three cards of Stats look over. */
internal enum class StatsRange(val days: Int) {
    WEEK(WEEK_DAYS),
    MONTH(MONTH_DAYS),
    QUARTER(QUARTER_DAYS),
}

/** One active habit's line in **Completion by habit** (S-04). */
@Immutable
internal data class CompletionRow(
    val id: String,
    val name: String,
    val color: ColorKey,
    val isPercent: Boolean,
    /** The share of due days completed, or a percentage habit's 30-day average; null when not due. */
    val percent: Int?,
    val current: Int,
    val best: Int,
)

/** The active habits in Habit order. A percentage habit shows its 30-day average for any [range]. */
internal fun completionRows(
    habits: List<Habit>,
    stats: Map<HabitId, HabitStats>,
    range: StatsRange,
): List<CompletionRow> = habits.filterNot { it.isArchived }.map { habit ->
    val figures = stats[habit.id]
    val isPercent = habit.kind == HabitKind.PERCENT
    val value = if (isPercent) figures?.average30 else figures?.rateFor(range)
    CompletionRow(
        id = habit.id.value,
        name = habit.name,
        color = habit.color,
        isPercent = isPercent,
        percent = value?.let(::shownPercent),
        current = figures?.streaks?.current ?: 0,
        best = figures?.streaks?.best ?: 0,
    )
}

private fun HabitStats.rateFor(range: StatsRange): Double? = when (range) {
    StatsRange.WEEK -> rate7
    StatsRange.MONTH -> rate30
    StatsRange.QUARTER -> rate90
}
