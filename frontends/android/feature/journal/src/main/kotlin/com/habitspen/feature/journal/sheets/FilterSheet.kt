package com.habitspen.feature.journal.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.HpSurfaceButton
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.model.Mood
import com.habitspen.core.ui.journal.moodLook
import com.habitspen.core.ui.journal.moodName
import com.habitspen.feature.journal.R
import com.habitspen.feature.journal.tab.FilterOptions
import com.habitspen.feature.journal.tab.JournalEvent

/** Mood, habit or Routine and tag: each a row of chips, one pick in each. A pick filters at once. */
@Composable
internal fun FilterSheetContent(
    options: FilterOptions,
    onEvent: (JournalEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).sheetPadding(),
        verticalArrangement = Arrangement.spacedBy(HpSpace.L),
    ) {
        Title(options = options, onEvent = onEvent)
        Section(stringResource(R.string.journal_filter_mood)) {
            for (mood in Mood.entries) {
                MoodOption(mood = mood, selected = options.mood == mood) { onEvent(JournalEvent.ToggleMood(mood)) }
            }
        }
        if (options.links.isNotEmpty()) {
            Section(stringResource(R.string.journal_filter_link)) {
                for (choice in options.links) {
                    Option(
                        label = choice.name,
                        selected = options.link == choice.link,
                        dot = HabitColors.forHabit(choice.color, HpTheme.colors.isDark).color,
                        onClick = { onEvent(JournalEvent.ToggleLink(choice.link)) },
                    )
                }
            }
        }
        if (options.tags.isNotEmpty()) {
            Section(stringResource(R.string.journal_filter_tags)) {
                for (tag in options.tags) {
                    Option(
                        label = stringResource(R.string.journal_tag, tag),
                        selected = options.tag == tag,
                        onClick = { onEvent(JournalEvent.ToggleTag(tag)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Title(options: FilterOptions, onEvent: (JournalEvent) -> Unit) {
    SheetTitleRow(title = stringResource(R.string.journal_filter)) {
        Row(horizontalArrangement = Arrangement.spacedBy(HpSpace.S)) {
            if (options.isSet) {
                HpSurfaceButton(
                    onClick = { onEvent(JournalEvent.ClearSheetFilters) },
                    contentPadding = PaddingValues(start = 17.dp, end = 15.dp),
                ) {
                    BasicText(
                        text = stringResource(R.string.journal_clear),
                        style = HpType.body(
                            sizeSp = 15f,
                            weight = FontWeight.SemiBold,
                            color = HpTheme.colors.onSurfaceStrong,
                            lineHeightMultiple = 1.1f,
                        ),
                    )
                }
            }
            HpPillButton(
                label = stringResource(R.string.journal_done),
                onClick = { onEvent(JournalEvent.CloseSheet) },
                reversed = true,
            )
        }
    }
}

@Composable
private fun Section(title: String, options: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(HpSpace.S)) {
        BasicText(
            text = title,
            style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = HpTheme.colors.muted),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
            verticalArrangement = Arrangement.spacedBy(HpSpace.S),
        ) {
            options()
        }
    }
}

@Composable
private fun MoodOption(mood: Mood, selected: Boolean, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val look = moodLook(mood, colors.isDark)
    Chip(
        label = moodName(mood),
        selected = selected,
        colors = ChipColors(
            ground = if (selected) look.tint else colors.surface,
            text = if (selected) look.text else colors.ink,
            edge = if (selected) look.text else colors.hairBorder,
            edgeWidth = if (selected) 1.5f else 1f,
        ),
        onClick = onClick,
    )
}

@Composable
private fun Option(label: String, selected: Boolean, onClick: () -> Unit, dot: Color? = null) {
    val colors = HpTheme.colors
    Chip(
        label = label,
        selected = selected,
        colors = ChipColors(
            ground = if (selected) colors.reverse else colors.surface,
            text = if (selected) colors.reverseInk else colors.ink,
            edge = if (selected) colors.reverse else colors.hairBorder,
            edgeWidth = 1f,
        ),
        onClick = onClick,
        dot = dot,
    )
}

private data class ChipColors(val ground: Color, val text: Color, val edge: Color, val edgeWidth: Float)

/** A choice of the sheet: 38 dp drawn inside a 48 dp place to tap. */
@Composable
private fun Chip(label: String, selected: Boolean, colors: ChipColors, onClick: () -> Unit, dot: Color? = null) {
    Box(
        modifier = Modifier
            .semantics(mergeDescendants = true) { this.selected = selected }
            .hpPress(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(color = colors.ground, shape = CircleShape)
                .border(width = colors.edgeWidth.dp, color = colors.edge, shape = CircleShape)
                .defaultMinSize(minHeight = 38.dp)
                .hpInsideEdge(colors.edgeWidth.dp)
                .padding(horizontal = 14.dp, vertical = HpSpace.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dot != null) {
                Box(Modifier.size(8.dp).background(color = dot, shape = CircleShape))
                Spacer(Modifier.width(7.dp))
            }
            BasicText(
                text = label,
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.text).forName(label),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
