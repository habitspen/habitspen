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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.longDateLabel
import com.habitspen.core.ui.journal.JournalBodyText
import com.habitspen.core.ui.journal.MoodChip
import com.habitspen.core.ui.journal.MoodChipPlace
import com.habitspen.feature.stats.R
import com.habitspen.feature.stats.completion.GrowingBar
import com.habitspen.feature.stats.page.CARD_RADIUS
import com.habitspen.feature.stats.page.cardSlice
import java.time.LocalDate

private const val PRESSED = 0.98f
private val ROW_INSET = 12.dp
private val TITLE_INSET = 6.dp
private val ROW_RADIUS = 20.dp
private val PICKED_EDGE = 2.dp

/** The share of due days in the last 7, 30 and 90 days, or the mean for a percentage habit (H-05). */
@Composable
internal fun CompletionCard(header: HabitHeader, completion: HabitCompletion, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val isPercent = header.kind == HabitKind.PERCENT
    val color = HabitColors.forHabit(header.color, colors.isDark).color
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = HpSpace.L)
            .hpSurface(colors, CARD_RADIUS, colors.card)
            .hpInsideEdge()
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CardTitle(
            title = stringResource(if (isPercent) R.string.habit_progress else R.string.habit_completion),
            about = stringResource(if (isPercent) R.string.habit_progress_about else R.string.habit_completion_about),
        )
        val rows = listOf(
            R.string.habit_last_7 to completion.week,
            R.string.habit_last_30 to completion.month,
            R.string.habit_last_90 to completion.quarter,
        )
        for ((label, percent) in rows) {
            val name = stringResource(label)
            val said = if (percent == null) {
                stringResource(R.string.habit_not_due)
            } else {
                stringResource(R.string.habit_percent, percent.toString())
            }
            RateRow(name = name, said = said, percent = percent, color = color)
        }
    }
}

@Composable
private fun RateRow(name: String, said: String, percent: Int?, color: Color) {
    val colors = HpTheme.colors
    Column(
        modifier = Modifier.clearAndSetSemantics { contentDescription = "$name: $said" },
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        Row {
            BasicText(
                text = name,
                style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = colors.ink),
                modifier = Modifier.weight(1f).alignByBaseline(),
            )
            BasicText(
                text = said,
                style = if (percent == null) {
                    HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.muted)
                } else {
                    HpType.display(sizeSp = 18f, color = colors.ink)
                },
                modifier = Modifier.alignByBaseline(),
            )
        }
        GrowingBar(percent = percent ?: 0, color = color)
    }
}

@Composable
private fun CardTitle(title: String, about: String) {
    Column(verticalArrangement = Arrangement.spacedBy(HpSpace.XS)) {
        CardHeading(title)
        CardAbout(about)
    }
}

@Composable
private fun CardHeading(title: String, modifier: Modifier = Modifier) {
    BasicText(
        text = title,
        style = HpType.heading(sizeSp = 20f, color = HpTheme.colors.ink, letterSpacingSp = -0.3f),
        modifier = modifier.semantics { heading() },
    )
}

@Composable
private fun CardAbout(about: String, modifier: Modifier = Modifier) {
    BasicText(text = about, style = HpType.body(sizeSp = 14f, color = HpTheme.colors.muted), modifier = modifier)
}

/**
 * One slice of a card that is made of list items. The boxed rows sit [ROW_INSET] from the card's
 * edge, and words sit [TITLE_INSET] further in.
 */
@Composable
private fun Slice(isFirst: Boolean, isLast: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = HpTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = if (isLast) HpSpace.L else 0.dp)
            .cardSlice(colors = colors, isFirst = isFirst, isLast = isLast)
            .padding(
                start = ROW_INSET,
                end = ROW_INSET,
                top = if (isFirst) 18.dp else HpSpace.XS,
                bottom = if (isLast) ROW_INSET else HpSpace.XS,
            ),
    ) {
        content()
    }
}

/** A note or a Journal entry in its own box inside the card. */
@Composable
private fun Modifier.rowBox(isPicked: Boolean = false): Modifier {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(ROW_RADIUS)
    val width = if (isPicked) PICKED_EDGE else 1.dp
    val edge = Modifier.border(width = width, color = if (isPicked) colors.ink else colors.hairBorder, shape = shape)
    return background(colors.surface, shape).then(edge).padding(horizontal = 14.dp, vertical = 12.dp)
}

/** The days that carry a note, newest first; a tap shows the day on the calendar. */
internal fun LazyListScope.notesCard(state: HabitPageUiState.Shown, onPick: (LocalDate) -> Unit, modifier: Modifier) {
    val notes = state.notes
    item(key = "notes-title") {
        Slice(isFirst = true, isLast = false, modifier = modifier) {
            Box(Modifier.padding(start = TITLE_INSET, end = TITLE_INSET, bottom = 6.dp)) {
                CardTitle(
                    title = stringResource(R.string.habit_notes),
                    about = stringResource(R.string.habit_notes_about),
                )
            }
        }
    }
    if (notes.isEmpty()) {
        item(key = "notes-none") {
            Slice(isFirst = false, isLast = true, modifier = modifier) {
                Words(stringResource(R.string.habit_notes_none))
            }
        }
        return
    }
    itemsIndexed(items = notes, key = { _, note -> "note-${note.day}" }) { index, note ->
        Slice(isFirst = false, isLast = index == notes.lastIndex, modifier = modifier) {
            NoteRow(
                note = note,
                today = state.calendar.today,
                isPicked = note.day == state.calendar.picked?.day,
                color = HabitColors.forHabit(state.header.color, HpTheme.colors.isDark).color,
                onPick = onPick,
            )
        }
    }
}

@Composable
private fun NoteRow(note: HabitNote, today: LocalDate, isPicked: Boolean, color: Color, onPick: (LocalDate) -> Unit) {
    val date = longDateLabel(note.day, today)
    val spoken = stringResource(R.string.habit_note_spoken, date, note.text)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .hpPress(onClick = { onPick(note.day) }, pressedScale = PRESSED)
            .rowBox(isPicked)
            .clearAndSetSemantics {
                contentDescription = spoken
                selected = isPicked
                onClick {
                    onPick(note.day)
                    true
                }
            },
        verticalArrangement = Arrangement.spacedBy(HpSpace.XS),
    ) {
        BasicText(text = date, style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = color))
        BasicText(
            text = note.text,
            style = HpType.body(sizeSp = 15f, color = HpTheme.colors.ink, lineHeightMultiple = 1.45f)
                .forName(note.text),
        )
    }
}

@Composable
private fun Words(text: String) {
    BasicText(
        text = text,
        style = HpType.body(sizeSp = 14f, color = HpTheme.colors.muted),
        modifier = Modifier.padding(horizontal = TITLE_INSET, vertical = HpSpace.XS),
    )
}

/** The Journal entries linked to the habit, each with its whole text. */
internal fun LazyListScope.entriesCard(state: HabitPageUiState.Shown, actions: HabitPageActions, modifier: Modifier) {
    val entries = state.entries
    item(key = "entries-title") {
        Slice(isFirst = true, isLast = false, modifier = modifier) {
            Column(modifier = Modifier.padding(start = TITLE_INSET, end = TITLE_INSET, bottom = 6.dp)) {
                // The button goes under the title where the two don't fit side by side.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(HpSpace.S),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    CardHeading(stringResource(R.string.habit_entries), Modifier.padding(end = HpSpace.S))
                    HpPillButton(
                        label = stringResource(R.string.habit_write_entry),
                        onClick = actions.write,
                        // It takes 40 of the line; a finger still finds 48 of it.
                        modifier = Modifier.height(40.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
                        reversed = true,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        spoken = stringResource(R.string.habit_write_spoken, state.header.name),
                    )
                }
                CardAbout(stringResource(R.string.habit_entries_about), Modifier.padding(top = HpSpace.XS))
            }
        }
    }
    if (entries.isEmpty()) {
        item(key = "entries-none") {
            Slice(isFirst = false, isLast = true, modifier = modifier) {
                Words(stringResource(R.string.habit_entries_none, state.header.name))
            }
        }
        return
    }
    itemsIndexed(items = entries, key = { _, entry -> "entry-${entry.id.value}" }) { index, entry ->
        Slice(isFirst = false, isLast = index == entries.lastIndex, modifier = modifier) {
            EntryRow(
                entry = entry,
                today = state.calendar.today,
                color = HabitColors.forHabit(state.header.color, HpTheme.colors.isDark).color,
                onEdit = actions.editEntry,
            )
        }
    }
}

@Composable
private fun EntryRow(entry: JournalEntry, today: LocalDate, color: Color, onEdit: (String) -> Unit) {
    val colors = HpTheme.colors
    val date = longDateLabel(entry.day, today)
    val spoken = stringResource(R.string.habit_entry_spoken, date)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .hpPress(onClick = { onEdit(entry.id.value) }, pressedScale = PRESSED)
            .rowBox()
            .semantics(mergeDescendants = true) { contentDescription = spoken },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HpSpace.S)) {
            BasicText(text = date, style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = color))
            entry.mood?.let { MoodChip(it, place = MoodChipPlace.HABIT_PAGE) }
        }
        if (entry.title.isNotEmpty()) {
            BasicText(
                text = entry.title,
                style = HpType.heading(sizeSp = 17f, color = colors.ink, letterSpacingSp = -0.2f).forName(entry.title),
            )
        }
        JournalBodyText(
            markdown = entry.body,
            style = HpType.body(sizeSp = 15f, color = colors.ink, lineHeightMultiple = 1.5f),
        )
        if (entry.sourceLabel.isNotEmpty()) {
            BasicText(
                text = stringResource(R.string.habit_added_via, entry.sourceLabel),
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.muted),
            )
        }
    }
}
