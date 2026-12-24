package com.habitspen.feature.stats

import com.habitspen.core.domain.scoring.DayTotals
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Mood
import com.habitspen.feature.stats.figures.CompletionRow
import com.habitspen.feature.stats.figures.LongestStreak
import com.habitspen.feature.stats.figures.MoodRow
import com.habitspen.feature.stats.figures.MoodSummary
import com.habitspen.feature.stats.figures.StatsRange
import com.habitspen.feature.stats.figures.StatsTiles
import com.habitspen.feature.stats.figures.TodayFigure
import com.habitspen.feature.stats.figures.statsMonth
import com.habitspen.feature.stats.figures.trendDays
import java.time.LocalDate
import java.time.YearMonth

internal val TODAY: LocalDate = LocalDate.of(2026, 11, 25)
internal val FIRST_DAY: LocalDate = LocalDate.of(2026, 10, 12)

internal fun totals(score: Double?, complete: Int = 4, due: Int = 5): DayTotals = DayTotals(
    score = score,
    due = if (score == null) 0 else due,
    done = complete,
    complete = complete,
    logged = complete,
)

/** Scores from [FIRST_DAY] to [TODAY] that rise and fall, with a day now and then on which nothing was due. */
internal val sampleTotals: Map<LocalDate, DayTotals> =
    generateSequence(FIRST_DAY) { it.plusDays(1) }
        .takeWhile { !it.isAfter(TODAY) }
        .mapIndexed { index, day -> day to totals(if (index % 9 == 4) null else (index * 37 % 101).toDouble()) }
        .toMap()

internal fun sampleRows(): List<CompletionRow> = listOf(
    CompletionRow(
        id = "a",
        name = "Read",
        color = ColorKey.BLUE,
        isPercent = false,
        percent = 80,
        current = 5,
        best = 12,
    ),
    CompletionRow(
        id = "b",
        name = "Water",
        color = ColorKey.GREEN,
        isPercent = true,
        percent = 65,
        current = 0,
        best = 12,
    ),
    CompletionRow(
        id = "c",
        name = "Walk",
        color = ColorKey.ORANGE,
        isPercent = false,
        percent = null,
        current = 0,
        best = 0,
    ),
)

internal val sampleMoods = MoodSummary(
    rows = listOf(
        MoodRow(mood = Mood.GREAT, entries = 3, average = 72),
        MoodRow(mood = Mood.GOOD, entries = 1, average = 60),
        MoodRow(mood = Mood.OKAY, entries = 0, average = null),
        MoodRow(mood = Mood.LOW, entries = 2, average = 41),
        MoodRow(mood = Mood.ROUGH, entries = 0, average = null),
    ),
    tagged = 6,
    entries = 9,
)

/** The tab on [TODAY] with something in every card. */
internal fun sampleState(picked: LocalDate? = null): StatsUiState.Shown {
    val month = YearMonth.from(TODAY)
    val months = listOf(month.minusMonths(1), month).map {
        statsMonth(month = it, totals = sampleTotals, today = TODAY, firstDay = FIRST_DAY)
    }
    return StatsUiState.Shown(
        through = TODAY,
        tiles = StatsTiles(
            today = TodayFigure(score = 80, complete = 4, due = 5),
            week = 74,
            weekChange = 5,
            month = 68,
            longest = LongestStreak(days = 12, name = "Read"),
        ),
        calendar = StatsCalendar(
            shown = month,
            first = month.minusMonths(1),
            last = month,
            months = months,
            picked = months.last().days.firstOrNull { it.day == picked },
        ),
        range = StatsRange.MONTH,
        trend = trendDays(sampleTotals, TODAY, StatsRange.MONTH.days),
        completion = sampleRows(),
        moods = sampleMoods,
    )
}
