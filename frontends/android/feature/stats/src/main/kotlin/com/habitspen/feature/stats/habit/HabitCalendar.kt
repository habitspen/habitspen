package com.habitspen.feature.stats.habit

import com.habitspen.core.domain.scoring.HabitLog
import com.habitspen.core.domain.scoring.Plan
import com.habitspen.core.domain.scoring.isSuccess
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitKind
import java.time.LocalDate
import java.time.YearMonth

private const val FULL_VALUE = 100

/** What one day of a habit's calendar is (`stage-c-screens.md §4.3`; H-03). */
internal enum class HabitDayStatus {
    DONE,
    CLEAN,
    PARTIAL,
    NOT_DONE,
    SLIPPED,
    MISSED,
    DUE_TODAY,
    NOT_DUE,
    BEFORE,
    FUTURE,
}

internal data class HabitDay(val day: LocalDate, val status: HabitDayStatus, val value: Int?, val note: String) {
    /** A day before the habit or still to come can't be tapped. */
    val canPick: Boolean get() = status != HabitDayStatus.BEFORE && status != HabitDayStatus.FUTURE
}

internal data class HabitMonth(val month: YearMonth, val days: List<HabitDay>, val due: Int, val done: Int)

/** What the calendar of one habit is worked out from. */
internal class HabitDays(
    habit: Habit,
    private val log: HabitLog?,
    private val notes: Map<LocalDate, String>,
    private val today: LocalDate,
) {
    private val kind = habit.kind
    private val plan = Plan(habit)

    /** The earlier of the start date and the first day logged, never after today. */
    val first: LocalDate = minOf(a = habit.startDate, b = log?.firstDay ?: habit.startDate, c = today)

    fun day(day: LocalDate): HabitDay {
        val outside = when {
            day.isAfter(today) -> HabitDayStatus.FUTURE
            day.isBefore(first) -> HabitDayStatus.BEFORE
            else -> null
        }
        if (outside != null) return HabitDay(day = day, status = outside, value = null, note = "")
        val value = log?.valueOn(day)
        val status = when {
            value != null -> loggedStatus(value)
            !plan.isScheduled(day) -> HabitDayStatus.NOT_DUE
            day == today -> HabitDayStatus.DUE_TODAY
            else -> HabitDayStatus.MISSED
        }
        return HabitDay(day = day, status = status, value = value, note = notes[day].orEmpty())
    }

    /** A logged day always counts as due; today, not logged yet, doesn't count. */
    fun month(month: YearMonth): HabitMonth {
        val days = (1..month.lengthOfMonth()).map { day(month.atDay(it)) }
        return HabitMonth(
            month = month,
            days = days,
            due = days.count { it.value != null || it.status == HabitDayStatus.MISSED },
            done = days.count { isSuccess(kind, it.value) },
        )
    }

    private fun loggedStatus(value: Int): HabitDayStatus = when {
        value >= FULL_VALUE && kind == HabitKind.AVOID -> HabitDayStatus.CLEAN
        value >= FULL_VALUE -> HabitDayStatus.DONE
        value > 0 -> HabitDayStatus.PARTIAL
        kind == HabitKind.AVOID -> HabitDayStatus.SLIPPED
        else -> HabitDayStatus.NOT_DONE
    }
}
