package com.habitspen.feature.journal.sheets

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.habitspen.core.ui.week.CalendarDays
import com.habitspen.core.ui.week.MonthCalendar
import java.time.LocalDate
import java.time.YearMonth

/** The first month an entry can be moved to. */
private val EARLIEST: YearMonth = YearMonth.of(2020, 1)

/** The month calendar an entry's day is picked from (choice C29): up to today, never later. */
@Composable
internal fun DayPickerContent(
    selected: LocalDate,
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    var month by rememberSaveable { mutableStateOf(YearMonth.from(minOf(a = selected, b = today))) }
    MonthCalendar(
        month = month,
        days = CalendarDays(today = today, selected = selected, earliest = EARLIEST, latest = today),
        onMonth = { month = it },
        onPick = onPick,
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).sheetPadding(),
    )
}
