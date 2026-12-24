package com.habitspen.feature.stats

import com.habitspen.core.data.Snapshot
import com.habitspen.core.domain.scoring.DayTotals
import com.habitspen.feature.stats.figures.MoodSummary
import com.habitspen.feature.stats.figures.StatsRange
import com.habitspen.feature.stats.figures.completionRows
import com.habitspen.feature.stats.figures.statsMonth
import com.habitspen.feature.stats.figures.statsTiles
import com.habitspen.feature.stats.figures.trendDays
import java.time.LocalDate
import java.time.YearMonth

// The longest trend, 90 days, and the seven before it that its first average needs.
private const val TREND_REACH = 97L

/** What was chosen on the tab; a null [month] is the current one, whatever month that is. */
internal data class StatsAsked(
    val today: LocalDate,
    val range: StatsRange = StatsRange.MONTH,
    val month: YearMonth? = null,
    val picked: LocalDate? = null,
)

/** The tab's state from [snapshot] and what was chosen. */
internal fun statsState(snapshot: Snapshot, asked: StatsAsked, moods: MoodSummary?): StatsUiState {
    val today = asked.today
    if (snapshot.habits.isEmpty()) return StatsUiState.Empty(today)
    val totals = totalsOf(snapshot = snapshot, start = today.minusDays(TREND_REACH), end = today)
    val stats = snapshot.habitStats(today)
    return StatsUiState.Shown(
        through = today,
        tiles = statsTiles(totals, snapshot.habits, stats, today),
        calendar = calendarOf(snapshot, asked),
        range = asked.range,
        trend = trendDays(totals = totals, today = today, days = asked.range.days),
        completion = completionRows(snapshot.habits, stats, asked.range),
        moods = moods,
    )
}

private fun totalsOf(snapshot: Snapshot, start: LocalDate, end: LocalDate): Map<LocalDate, DayTotals> =
    snapshot.scores(start, end).associate { it.day to it.totals }

private fun calendarOf(snapshot: Snapshot, asked: StatsAsked): StatsCalendar {
    val today = asked.today
    val firstDay = snapshot.earliestDataDay(today)
    val first = YearMonth.from(firstDay)
    val last = YearMonth.from(today)
    val shown = (asked.month ?: last).coerceIn(minimumValue = first, maximumValue = last)
    val months = listOf(shown.minusMonths(1), shown, shown.plusMonths(1))
        .filter { it in first..last }
        .map { month ->
            val end = minOf(a = month.atEndOfMonth(), b = today)
            statsMonth(month, totalsOf(snapshot = snapshot, start = month.atDay(1), end = end), today, firstDay)
        }
    val picked = months.first { it.month == shown }.days.firstOrNull { it.day == asked.picked && it.canPick }
    return StatsCalendar(shown = shown, first = first, last = last, months = months, picked = picked)
}
