package com.habitspen.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance

/** How a habit is logged: "Check-off", "Percentage" or "Avoid". */
@Composable
public fun logLabel(kind: HabitKind): String = stringResource(
    when (kind) {
        HabitKind.CHECK -> R.string.ui_log_check
        HabitKind.PERCENT -> R.string.ui_log_percent
        HabitKind.AVOID -> R.string.ui_log_avoid
    },
)

/** What logging a habit of this [kind] means, under the Type choice. */
@Composable
public fun logHint(kind: HabitKind): String = stringResource(
    when (kind) {
        HabitKind.CHECK -> R.string.ui_log_check_hint
        HabitKind.PERCENT -> R.string.ui_log_percent_hint
        HabitKind.AVOID -> R.string.ui_log_avoid_hint
    },
)

/** "Low", "Medium" or "High". */
@Composable
public fun weightLabel(importance: Importance): String = stringResource(
    when (importance) {
        Importance.LOW -> R.string.ui_weight_low
        Importance.MEDIUM -> R.string.ui_weight_medium
        Importance.HIGH -> R.string.ui_weight_high
    },
)

/** What an [importance] weighs in the daily score. */
@Composable
public fun weightHint(importance: Importance): String = stringResource(
    when (importance) {
        Importance.LOW -> R.string.ui_weight_low_hint
        Importance.MEDIUM -> R.string.ui_weight_medium_hint
        Importance.HIGH -> R.string.ui_weight_high_hint
    },
)
