package com.habitspen.feature.stats.habit

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.habitspen.feature.stats.R

/** *"Done"*, *"Stayed clean"*, *"65% done"* and the rest. */
@Composable
internal fun statusText(day: HabitDay): String = if (day.status == HabitDayStatus.PARTIAL) {
    stringResource(R.string.habit_status_partial, day.value ?: 0)
} else {
    stringResource(statusWords(day.status))
}

private fun statusWords(status: HabitDayStatus): Int = when (status) {
    HabitDayStatus.DONE, HabitDayStatus.PARTIAL -> R.string.habit_status_done
    HabitDayStatus.CLEAN -> R.string.habit_status_clean
    HabitDayStatus.NOT_DONE -> R.string.habit_status_not_done
    HabitDayStatus.SLIPPED -> R.string.habit_status_slipped
    HabitDayStatus.MISSED -> R.string.habit_status_missed
    HabitDayStatus.DUE_TODAY -> R.string.habit_status_due_today
    HabitDayStatus.NOT_DUE -> R.string.habit_status_not_due
    HabitDayStatus.BEFORE -> R.string.habit_status_before
    HabitDayStatus.FUTURE -> R.string.habit_status_future
}
