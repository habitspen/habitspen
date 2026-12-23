package com.habitspen.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.habitspen.core.model.WEEKDAY_SHORT
import com.habitspen.core.model.WeekdayMask
import java.time.DayOfWeek

/** Up to this many picked days are named one by one. */
private const val DAYS_NAMED = 3

/**
 * A schedule in words (`hpDaysText`): "Every day", "No days", "Weekdays", "Weekends", "Mon, Wed"
 * or "4 days a week".
 */
@Composable
public fun daysText(mask: WeekdayMask): String {
    val picked = DayOfWeek.entries.filter { it in mask }
    return when {
        mask == WeekdayMask.EVERY_DAY -> stringResource(R.string.ui_days_every_day)
        mask == WeekdayMask.NONE -> stringResource(R.string.ui_days_none)
        mask == WeekdayMask.WEEKDAYS -> stringResource(R.string.ui_days_weekdays)
        mask == WeekdayMask.WEEKENDS -> stringResource(R.string.ui_days_weekends)
        picked.size <= DAYS_NAMED -> picked.joinToString(", ") { WEEKDAY_SHORT[it.ordinal] }
        else -> pluralStringResource(id = R.plurals.ui_days_a_week, count = picked.size, picked.size)
    }
}

/**
 * [daysText] as it reads in the middle of a line (`hpLowerDaysPhrase`): "every day", while day
 * names keep their capitals.
 */
@Composable
public fun daysPhrase(mask: WeekdayMask): String {
    val text = daysText(mask)
    val namesDays = mask != WeekdayMask.EVERY_DAY &&
        mask != WeekdayMask.WEEKDAYS &&
        mask != WeekdayMask.WEEKENDS &&
        mask != WeekdayMask.NONE &&
        DayOfWeek.entries.count { it in mask } <= DAYS_NAMED
    return if (namesDays) text else text.replaceFirstChar { it.lowercaseChar() }
}

/** The days a Routine rings, as its row says them: "every day", "Mon–Fri", "Sat–Sun". */
@Composable
public fun ringDaysText(mask: WeekdayMask): String = when (mask) {
    WeekdayMask.EVERY_DAY -> stringResource(R.string.ui_ring_days_every_day)
    WeekdayMask.WEEKDAYS -> stringResource(R.string.ui_ring_days_weekdays)
    WeekdayMask.WEEKENDS -> stringResource(R.string.ui_ring_days_weekends)
    else -> daysPhrase(mask)
}
