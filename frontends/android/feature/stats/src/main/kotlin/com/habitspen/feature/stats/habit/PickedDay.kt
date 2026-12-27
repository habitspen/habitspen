package com.habitspen.feature.stats.habit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.HpSurfaceButton
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.model.longDateLabel
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.feature.stats.R
import java.time.LocalDate

private val NOTE_INDENT = 22.dp

/** A quiet button with words alone, as in today's app. */
private val WORDS_ONLY_PADDING = PaddingValues(start = 17.dp, end = 15.dp)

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
    Column(modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
        // A line between the legend and the picked day.
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        Row(modifier = Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            // What the day was, its saved note indented under the words; the button beside both.
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DaySwatch(day)
                    BasicText(
                        text = stringResource(R.string.habit_picked, statusText(day), date),
                        style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = colors.ink),
                        modifier = Modifier.padding(start = HpSpace.S),
                    )
                }
                if (day.note.isNotEmpty()) {
                    BasicText(
                        text = stringResource(R.string.habit_note_quoted, day.note.trimWhiteSpace()),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = HpType.body(sizeSp = 14f, color = colors.muted).forName(day.note),
                        modifier = Modifier.padding(start = NOTE_INDENT, top = HpSpace.XS),
                    )
                }
            }
            HpPillButton(
                label = stringResource(R.string.habit_open_day),
                onClick = { onOpenDay(day.day) },
                modifier = Modifier.padding(start = 10.dp),
                reversed = true,
                minHeight = 44.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        // Only a logged day has an entry that can carry a note.
        if (day.value != null) {
            Column(modifier = Modifier.padding(top = HpSpace.M)) {
                Note(day = day, date = date, draft = draft, onEvent = onEvent)
            }
        }
    }
}

@Composable
private fun DaySwatch(day: HabitDay) {
    val colors = HpTheme.colors
    val value = day.value
    val shape = RoundedCornerShape(4.dp)
    val ground = when {
        value != null -> Modifier.background(colors.calendarShade(HpColors.shadeLevel(value.toDouble())), shape)
        day.status == HabitDayStatus.MISSED -> Modifier.background(colors.calendarShade(0), shape)
        else -> Modifier.border(1.5.dp, colors.lineStrong, shape)
    }
    Box(modifier = Modifier.size(14.dp).then(ground))
}

@Composable
private fun Note(day: HabitDay, date: String, draft: String?, onEvent: (HabitPageEvent) -> Unit) {
    if (draft == null) {
        HpSurfaceButton(onClick = { onEvent(HabitPageEvent.EditNote) }, minHeight = 44.dp) {
            HpIcon(icon = HpHabitIcons.PENCIL, size = 16.dp, tint = HpTheme.colors.onSurfaceStrong)
            ButtonWords(stringResource(if (day.note.isEmpty()) R.string.habit_note_add else R.string.habit_note_edit))
        }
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
    NoteField(
        value = draft,
        onValueChange = { onEvent(HabitPageEvent.TypeNote(it)) },
        hint = stringResource(R.string.habit_note_hint),
        modifier = Modifier.padding(top = HpSpace.S, bottom = 10.dp).focusRequester(focus),
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S, Alignment.End),
        modifier = Modifier.fillMaxWidth(),
    ) {
        HpSurfaceButton(
            onClick = { onEvent(HabitPageEvent.CancelNote) },
            contentPadding = WORDS_ONLY_PADDING,
            minHeight = 44.dp,
        ) {
            ButtonWords(stringResource(R.string.habit_note_cancel))
        }
        HpPillButton(
            label = stringResource(R.string.habit_note_save),
            onClick = { onEvent(HabitPageEvent.SaveNote) },
            enabled = draft.trimWhiteSpace() != day.note.trimWhiteSpace(),
            reversed = true,
            minHeight = 44.dp,
        )
    }
}

/** The words of a quiet button on this card. */
@Composable
private fun ButtonWords(words: String) {
    BasicText(
        text = words,
        style = HpType.body(
            sizeSp = 15f,
            weight = FontWeight.SemiBold,
            color = HpTheme.colors.onSurfaceStrong,
            lineHeightMultiple = 1.1f,
        ),
    )
}
