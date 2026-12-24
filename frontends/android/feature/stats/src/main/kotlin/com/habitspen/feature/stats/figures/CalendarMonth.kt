package com.habitspen.feature.stats.figures

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.scoring.DayTotals
import java.time.LocalDate
import java.time.YearMonth

/** What a day of the Stats calendar can be. */
internal enum class StatsDayKind { BEFORE, FUTURE, NOTHING_DUE, SCORED }

/** One day of the Stats calendar; [percent], [complete] and [due] count for a scored day. */
@Immutable
internal data class StatsDay(
    val day: LocalDate,
    val kind: StatsDayKind,
    val isToday: Boolean = false,
    val percent: Int = 0,
    val complete: Int = 0,
    val due: Int = 0,
) {
    /** True for a day that can be picked. */
    val canPick: Boolean get() = kind == StatsDayKind.NOTHING_DUE || kind == StatsDayKind.SCORED
}

/** A month of the Stats calendar; [average] leaves out today. */
@Immutable
internal data class StatsMonth(val month: YearMonth, val days: List<StatsDay>, val average: Int?)

/** The days of [month] as seen on [today], when nothing is recorded before [firstDay] (S-02). */
internal fun statsMonth(
    month: YearMonth,
    totals: Map<LocalDate, DayTotals>,
    today: LocalDate,
    firstDay: LocalDate,
): StatsMonth {
    val finished = ArrayList<Double?>()
    val days = (1..month.lengthOfMonth()).map { number ->
        val day = month.atDay(number)
        val total = totals[day]
        val score = total?.score
        when {
            day.isAfter(today) -> StatsDay(day, StatsDayKind.FUTURE)

            day.isBefore(firstDay) -> StatsDay(day, StatsDayKind.BEFORE)

            score == null -> StatsDay(day, StatsDayKind.NOTHING_DUE, isToday = day == today)

            else -> {
                if (day != today) finished.add(score)
                StatsDay(
                    day = day,
                    kind = StatsDayKind.SCORED,
                    isToday = day == today,
                    percent = shownPercent(score),
                    complete = total.complete,
                    due = total.due,
                )
            }
        }
    }
    return StatsMonth(month = month, days = days, average = avgRounded(finished))
}
