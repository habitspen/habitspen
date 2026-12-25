package com.habitspen.feature.stats.habit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpNameInput
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.domain.limits.MAX_NOTE
import com.habitspen.core.model.longDateLabel
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.feature.stats.R
import java.time.LocalDate

/** The picked day under the calendar: what it was, its note and the way to it (H-04). */
@Composable
internal fun PickedDay(
    day: HabitDay,
    today: LocalDate,
    draft: String?,
    onEvent: (HabitPageEvent) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
) {
    val colors = HpTheme.colors
    val date = longDateLabel(day.day, today)
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        // A line between the legend and the picked day.
        Box(Modifier.fillMaxWidth().padding(bottom = HpSpace.S).height(1.dp).background(colors.line))
        Row(verticalAlignment = Alignment.CenterVertically) {
            DaySwatch(day)
            BasicText(
                text = stringResource(R.string.habit_picked, statusText(day), date),
                style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.ink),
                modifier = Modifier.weight(1f).padding(horizontal = HpSpace.S),
            )
            HpPillButton(
                label = stringResource(R.string.habit_open_day),
                onClick = { onOpenDay(day.day) },
                reversed = true,
                compact = true,
            )
        }
        if (day.note.isNotEmpty() && draft == null) {
            BasicText(
                text = stringResource(R.string.habit_note_quoted, day.note),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = HpType.body(sizeSp = 14f, color = colors.muted).forName(day.note),
            )
        }
        // Only a logged day has an entry that can carry a note.
        if (day.value != null) Note(day = day, date = date, draft = draft, onEvent = onEvent)
    }
}

@Composable
private fun DaySwatch(day: HabitDay) {
    val colors = HpTheme.colors
    val value = day.value
    val shape = RoundedCornerShape(5.dp)
    val ground = when {
        value != null -> Modifier.background(colors.calendarShade(HpColors.shadeLevel(value.toDouble())), shape)
        day.status == HabitDayStatus.MISSED -> Modifier.background(colors.calendarShade(0), shape)
        else -> Modifier.border(1.5.dp, colors.lineStrong, shape)
    }
    Box(modifier = Modifier.size(16.dp).then(ground))
}

@Composable
private fun Note(day: HabitDay, date: String, draft: String?, onEvent: (HabitPageEvent) -> Unit) {
    if (draft == null) {
        HpPillButton(
            label = stringResource(if (day.note.isEmpty()) R.string.habit_note_add else R.string.habit_note_edit),
            onClick = { onEvent(HabitPageEvent.EditNote) },
            primary = false,
            compact = true,
        )
        return
    }
    BasicText(
        text = stringResource(R.string.habit_note_for, date),
        style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = HpTheme.colors.muted),
    )
    val focus = remember { FocusRequester() }
    // Once, when the note is opened: not again when the card comes back into view.
    var isFresh by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(focus) {
        if (isFresh) focus.requestFocus()
        isFresh = false
    }
    HpNameInput(
        modifier = Modifier.focusRequester(focus),
        value = draft,
        onValueChange = { onEvent(HabitPageEvent.TypeNote(it)) },
        softMax = MAX_NOTE,
        hardMax = MAX_NOTE,
        placeholder = stringResource(R.string.habit_note_hint),
        singleLine = false,
        imeAction = ImeAction.Default,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S, Alignment.End),
        modifier = Modifier.fillMaxWidth(),
    ) {
        HpPillButton(
            label = stringResource(R.string.habit_note_cancel),
            onClick = { onEvent(HabitPageEvent.CancelNote) },
            primary = false,
            compact = true,
        )
        HpPillButton(
            label = stringResource(R.string.habit_note_save),
            onClick = { onEvent(HabitPageEvent.SaveNote) },
            enabled = draft.trimWhiteSpace() != day.note.trimWhiteSpace(),
            compact = true,
        )
    }
}
