package com.habitspen.feature.stats.figures

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.scoring.DayTotals
import java.time.LocalDate

private const val ROLLING = 7

/** One finished day of the trend: its score, and the average of the seven days that end with it. */
@Immutable
internal data class TrendDay(val day: LocalDate, val score: Int?, val average: Int?)

/** The last [days] finished days before [today], oldest first (S-03). */
internal fun trendDays(totals: Map<LocalDate, DayTotals>, today: LocalDate, days: Int): List<TrendDay> =
    (days downTo 1).map { ago ->
        val day = today.minusDays(ago.toLong())
        TrendDay(
            day = day,
            score = totals[day]?.score?.let(::shownPercent),
            average = avgRounded((0 until ROLLING).map { totals[day.minusDays(it.toLong())]?.score }),
        )
    }
