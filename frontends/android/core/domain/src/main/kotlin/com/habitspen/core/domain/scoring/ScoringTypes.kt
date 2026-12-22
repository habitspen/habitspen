package com.habitspen.core.domain.scoring

import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitKind
import java.time.LocalDate

/** Streak and perfect-run calculations never look further back than this many days (03b §2.1). */
public const val MAX_HISTORY_DAYS: Int = 3660

/**
 * One habit that counts toward a day's score and totals (03b §2.1).
 */
public data class Counted(
    /** Habit logging mode (`CHECK`, `PERCENT`, or `AVOID`). */
    val kind: HabitKind,
    /** Score weight from [com.habitspen.core.model.Importance.wire] (`1`, `2`, or `3`). */
    val importance: Int,
    /** Logged value in `0..100`, or null when unlogged. */
    val value: Int?,
)

/**
 * Summary figures for one calendar day (03b §2.1).
 */
public data class DayTotals(
    /** Importance-weighted score rounded to one decimal, or null when nothing counts. */
    val score: Double?,
    /** Number of habits counting on this day (scheduled or logged). */
    val due: Int,
    /** Number of streak successes on this day (any progress > 0 for percentage habits). */
    val done: Int,
    /** Number of habits at 100 ("x of y done"). */
    val complete: Int,
    /** Number of counted habits with a logged value. */
    val logged: Int,
) {
    /** True iff at least one habit counted and every counted habit reached 100 (never from rounded score). */
    public val isPerfect: Boolean
        get() = due > 0 && complete == due
}

/**
 * One habit row shown on a calendar day's view (03b §2.1).
 */
public data class DayItem(
    /** Live habit record. */
    val habit: Habit,
    /** Logged value for this day, or null when unlogged. */
    val value: Int?,
    /** Whether this habit's entry on this day has a non-empty note. */
    val hasNote: Boolean,
)

/**
 * Habits counting on [day] together with the day's totals (03b §2.1).
 */
public data class DayView(
    /** Calendar day represented by this view. */
    val day: LocalDate,
    /** Counted habits in Habit order. */
    val items: List<DayItem>,
    /** Aggregated score and counts for [day]. */
    val totals: DayTotals,
)

/**
 * Daily totals for one calendar [day] inside a range query (03b §2.1).
 */
public data class DayPoint(
    /** Calendar day represented by this point. */
    val day: LocalDate,
    /** Aggregated score and counts for [day]. */
    val totals: DayTotals,
)

/**
 * Current and best streak counts for a habit (03b §2.1).
 */
public data class Streaks(
    /** Active streak as of the queried day. */
    val current: Int,
    /** Longest streak observed within [MAX_HISTORY_DAYS] up to the queried day. */
    val best: Int,
)

/**
 * Completion rate (%) and average value over a rolling window of days (03b §2.1).
 */
public data class WindowStats(
    /** Success rate percentage rounded to one decimal, or null if nothing was due. */
    val rate: Double?,
    /** Mean logged value rounded to one decimal, or null if nothing was due. */
    val average: Double?,
)

/**
 * Full statistics summary for one habit as of a day (03b §2.1).
 */
public data class HabitStats(
    /** Current and best streaks. */
    val streaks: Streaks,
    /** 7-day success rate percentage, or null. */
    val rate7: Double?,
    /** 30-day success rate percentage, or null. */
    val rate30: Double?,
    /** 90-day success rate percentage, or null. */
    val rate90: Double?,
    /** 7-day average value, or null. */
    val average7: Double?,
    /** 30-day average value, or null. */
    val average30: Double?,
    /** 90-day average value, or null. */
    val average90: Double?,
    /** Total successes logged on or before the queried day. */
    val totalDone: Int,
)

/**
 * Live flame state shown on a habit's Tile for a viewed day (03b §2.1, §2.5).
 */
public data class TileStreak(
    /** Streak number shown next to the flame. */
    val count: Int,
    /** True when the flame is lit for the viewed day. */
    val lit: Boolean,
)
