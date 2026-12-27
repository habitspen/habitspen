package com.habitspen.feature.journal.writer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.controls.rememberEchoedTextState
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.domain.limits.MAX_ENTRY_TITLE
import com.habitspen.core.model.clampTypedText
import com.habitspen.core.ui.journal.moodLook
import com.habitspen.core.ui.journal.moodName
import com.habitspen.feature.journal.R
import com.habitspen.feature.journal.sheets.promptBar

/** *Added via …*, on an entry an assistant wrote. */
@Composable
internal fun WriterSource(source: String) {
    val colors = HpTheme.colors
    Row(modifier = Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(colors.accent, CircleShape))
        Spacer(Modifier.width(7.dp))
        BasicText(
            text = stringResource(R.string.journal_added_via, source),
            style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.muted),
        )
    }
}

/** The day, and *now* for a new entry of today or the time of one that is edited. Opens the days. */
@Composable
internal fun DateRow(state: WriterUiState, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val label = when {
        state.time.isNotEmpty() -> stringResource(R.string.journal_day_time, state.dayLabel, state.time)
        state.isNew && state.day == state.today -> stringResource(R.string.journal_day_now, state.dayLabel)
        else -> state.dayLabel
    }
    val spoken = stringResource(R.string.journal_date_spoken, label)
    Row(
        modifier = Modifier
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .hpPress(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HpIcon(icon = HpUiIcons.CLOCK, size = 17.dp, tint = colors.muted)
        Spacer(Modifier.width(6.dp))
        BasicText(
            text = label,
            modifier = Modifier.weight(1f, fill = false),
            style = HpType.body(sizeSp = 15f, weight = FontWeight.SemiBold, color = colors.muted),
        )
        Spacer(Modifier.width(4.dp))
        HpIcon(icon = HpUiIcons.DOWN, size = 16.dp, tint = colors.muted)
    }
}

/** At most [MAX_ENTRY_TITLE] characters; an already longer one may only get shorter. */
private val titleLength = InputTransformation {
    val typed = asCharSequence().toString()
    val kept = clampTypedText(
        next = typed,
        previous = originalText.toString(),
        softMax = MAX_ENTRY_TITLE,
        hardMax = MAX_ENTRY_TITLE,
    )
    if (kept != typed) replace(start = 0, end = length, text = kept)
}

@Composable
internal fun TitleField(title: String, onTitle: (String) -> Unit) {
    val colors = HpTheme.colors
    val state = rememberEchoedTextState(value = title, onValueChange = onTitle)
    val style = HpType.display(
        sizeSp = 24f,
        weight = FontWeight.SemiBold,
        color = colors.ink,
        letterSpacingSp = -0.4f,
        lineHeightMultiple = 1.2f,
    )
    val hint = stringResource(R.string.journal_title_hint)
    BasicTextField(
        state = state,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
        inputTransformation = titleLength,
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 2),
        textStyle = style.forName(title),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        cursorBrush = SolidColor(colors.accent),
        decorator = TextFieldDecorator { inner ->
            if (state.text.isEmpty()) BasicText(text = hint, style = style.copy(color = colors.placeholder))
            inner()
        },
    )
}

/** The prompt the entry answers, with a × to take it away. */
@Composable
internal fun ChosenPrompt(prompt: String, onRemove: () -> Unit) {
    val colors = HpTheme.colors
    val remove = stringResource(R.string.journal_remove_prompt)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .promptBar(colors.accent)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = prompt,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            style = HpType.body(
                sizeSp = 14.5f,
                weight = FontWeight.SemiBold,
                color = colors.muted,
                lineHeightMultiple = 1.4f,
            ).forName(prompt),
        )
        Box(
            modifier = Modifier
                .semantics { contentDescription = remove }
                .hpPress(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(icon = HpUiIcons.CLOSE, size = 16.dp, tint = colors.muted)
        }
    }
}

/** What is attached, each with a ×: the mood, the habit or Routine, and stored tags. */
@Composable
internal fun Attached(state: WriterUiState, onEvent: (WriterEvent) -> Unit) {
    val mood = state.mood
    val link = state.link
    if (mood == null && link == null && state.tags.isEmpty()) return
    val colors = HpTheme.colors
    FlowRow(
        modifier = Modifier.padding(top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (mood != null) {
            val look = moodLook(mood, colors.isDark)
            RemovableChip(label = moodName(mood), ground = look.tint, ink = look.text, border = null) {
                onEvent(WriterEvent.PickMood(null))
            }
        }
        if (link != null) {
            val dot = HabitColors.forPalette(link.color.palette, colors.isDark).color
            RemovableChip(label = link.name, ground = colors.card, ink = colors.ink, dot = dot) {
                onEvent(WriterEvent.PickLink(null))
            }
        }
        for (tag in state.tags) {
            val label = stringResource(R.string.journal_tag, tag)
            RemovableChip(label = label, ground = colors.card, ink = colors.accentText) {
                onEvent(WriterEvent.RemoveTag(tag))
            }
        }
    }
}

// Reason: a chip's words, its three colours and its action are one public contract.
@Suppress("LongParameterList")
@Composable
private fun RemovableChip(
    label: String,
    ground: Color,
    ink: Color,
    dot: Color? = null,
    border: Color? = HpTheme.colors.hairBorder,
    onRemove: () -> Unit,
) {
    val spoken = stringResource(R.string.journal_remove, label)
    Box(
        modifier = Modifier
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .hpPress(onClick = onRemove)
            .padding(vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        val edge = if (border == null) Modifier else Modifier.border(1.dp, border, CircleShape)
        Row(
            modifier = Modifier
                .background(color = ground, shape = CircleShape)
                .then(edge)
                .defaultMinSize(minHeight = 34.dp)
                .hpInsideEdge()
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dot != null) {
                Box(Modifier.size(8.dp).background(dot, CircleShape))
                Spacer(Modifier.width(6.dp))
            }
            BasicText(
                text = label,
                modifier = Modifier.weight(1f, fill = false),
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = ink).forName(label),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            HpIcon(icon = HpUiIcons.CLOSE, size = 14.dp, tint = ink)
        }
    }
}
