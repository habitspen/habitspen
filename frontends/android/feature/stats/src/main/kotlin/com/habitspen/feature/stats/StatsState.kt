package com.habitspen.feature.stats

import androidx.compose.runtime.Immutable
import com.habitspen.feature.stats.figures.CompletionRow
import com.habitspen.feature.stats.figures.MoodSummary
import com.habitspen.feature.stats.figures.StatsDay
import com.habitspen.feature.stats.figures.StatsMonth
import com.habitspen.feature.stats.figures.StatsRange
import com.habitspen.feature.stats.figures.StatsTiles
import com.habitspen.feature.stats.figures.TrendDay
import java.time.LocalDate
import java.time.YearMonth

/** The calendar card: the month shown, how far it goes, and that month with its two neighbours. */
@Immutable
internal data class StatsCalendar(
    val shown: YearMonth,
    val first: YearMonth,
    val last: YearMonth,
    val months: List<StatsMonth>,
    val picked: StatsDay? = null,
)

/** What the Stats tab shows. */
@Immutable
internal sealed interface StatsUiState {
    /** The figures aren't worked out yet. */
    data object Reading : StatsUiState

    /** There is no habit at all. */
    data class Empty(val through: LocalDate) : StatsUiState

    /** The tab with its cards; [moods] is null until the journal has been read. */
    data class Shown(
        val through: LocalDate,
        val tiles: StatsTiles,
        val calendar: StatsCalendar,
        val range: StatsRange,
        val trend: List<TrendDay>,
        val completion: List<CompletionRow>,
        val moods: MoodSummary?,
    ) : StatsUiState
}

/** What someone does on the Stats tab. */
internal sealed interface StatsEvent {
    /** The tab came into view or left it; nothing is worked out while it is out of view. */
    data class InView(val isShown: Boolean) : StatsEvent

    /** 7, 30 or 90 days. */
    data class PickRange(val range: StatsRange) : StatsEvent

    /** Another month of the calendar. */
    data class ShowMonth(val month: YearMonth) : StatsEvent

    /** A day of the calendar was tapped; the picked one lets go. */
    data class PickDay(val day: LocalDate) : StatsEvent
}

/** Where the taps of the tab go: its own [event]s, and the ways out of it. */
internal class StatsActions(
    val event: (StatsEvent) -> Unit,
    val openHabit: (String) -> Unit,
    val openDay: (LocalDate) -> Unit,
    val manageHabits: () -> Unit,
)
