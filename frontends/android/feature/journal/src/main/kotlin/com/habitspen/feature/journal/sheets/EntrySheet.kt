package com.habitspen.feature.journal.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpCircleButton
import com.habitspen.core.designsystem.controls.HpTallSheet
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.model.JournalLink
import com.habitspen.core.ui.journal.MoodChip
import com.habitspen.core.ui.journal.journalBody
import com.habitspen.core.ui.journal.journalParts
import com.habitspen.feature.journal.R
import com.habitspen.feature.journal.tab.EntryView
import com.habitspen.feature.journal.tab.LinkedName

/** How much of the screen the entry, the writer and their like take. */
internal const val TALL_SHEET = 0.96f
private val CLOSE_WIDTH = 96.dp

private val PROMPT_BAR = 3.dp

/** What can be done from an entry's sheet. */
internal data class EntryActions(
    val onClose: () -> Unit,
    val onEdit: () -> Unit,
    val onDelete: () -> Unit,
    val onPickDay: () -> Unit,
    val onTag: (String) -> Unit,
    val onLink: (JournalLink) -> Unit,
)

/** One entry, whole (J-04, `stage-c-journal.md §6`). */
@Composable
internal fun EntryContent(entry: EntryView, actions: EntryActions, modifier: Modifier = Modifier) {
    HpTallSheet(share = TALL_SHEET, modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            EntryHeader(actions)
            EntryWords(entry = entry, actions = actions)
        }
    }
}

/** A list, so that the longest entry with its hundreds of lines opens at once. */
@Composable
private fun EntryWords(entry: EntryView, actions: EntryActions) {
    val parts = remember(entry.body) { journalParts(entry.body) }
    val style = HpType.body(
        sizeSp = 17.5f,
        weight = FontWeight.Medium,
        color = HpTheme.colors.ink,
        lineHeightMultiple = 1.55f,
    ).forName(entry.body)
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 28.dp),
    ) {
        item(key = "head") {
            Column {
                if (entry.title.isNotEmpty()) EntryTitle(entry.title)
                DatePill(entry = entry, onClick = actions.onPickDay)
                MoodAndJournal(entry)
                if (entry.prompt.isNotEmpty()) PromptQuote(entry.prompt)
            }
        }
        journalBody(parts = parts, style = style, onTag = actions.onTag)
        item(key = "foot") {
            Column {
                LinksAndTags(entry = entry, actions = actions)
                if (entry.source.isNotEmpty()) Source(entry.source)
            }
        }
    }
}

@Composable
private fun EntryHeader(actions: EntryActions) {
    val colors = HpTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 10.dp, end = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .hpPress(onClick = actions.onClose)
                // Today's app gives the word a box this wide, and all of it takes the tap.
                .widthIn(min = CLOSE_WIDTH)
                .heightIn(min = 44.dp)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = stringResource(R.string.journal_close),
                style = HpType.body(sizeSp = 16f, weight = FontWeight.SemiBold, color = colors.muted),
            )
        }
        Spacer(Modifier.weight(1f))
        HpCircleButton(
            icon = HpUiIcons.PEN,
            contentDescription = stringResource(R.string.journal_edit_entry),
            onClick = actions.onEdit,
            diameter = 44.dp,
        )
        Spacer(Modifier.width(8.dp))
        HpCircleButton(
            icon = HpHabitIcons.TRASH,
            contentDescription = stringResource(R.string.journal_delete_entry),
            onClick = actions.onDelete,
            diameter = 44.dp,
            tint = colors.destructive,
        )
    }
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.line))
}

@Composable
private fun EntryTitle(title: String) {
    BasicText(
        text = title,
        modifier = Modifier.padding(bottom = 10.dp).semantics { heading() },
        style = HpType.heading(sizeSp = 28f, color = HpTheme.colors.ink, letterSpacingSp = -0.5f)
            .forName(title),
    )
}

@Composable
private fun DatePill(entry: EntryView, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val spoken = stringResource(R.string.journal_date_change, entry.dayLabel, entry.time)
    Box(
        modifier = Modifier
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .hpPress(onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Pill(color = colors.card, border = colors.hairBorder) {
            HpIcon(icon = HpHabitIcons.CALENDAR, size = 15.dp, tint = colors.muted)
            Spacer(Modifier.width(7.dp))
            BasicText(
                text = stringResource(R.string.journal_day_time, entry.dayLabel, entry.time),
                modifier = Modifier.weight(1f, fill = false),
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.muted, tabular = true),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(5.dp))
            HpIcon(icon = HpUiIcons.DOWN, size = 14.dp, tint = colors.muted)
        }
    }
}

@Composable
private fun MoodAndJournal(entry: EntryView) {
    val colors = HpTheme.colors
    val journal = entry.journalName
    if (entry.mood == null && journal == null) return
    FlowRow(
        modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        entry.mood?.let { MoodChip(it) }
        if (journal != null) {
            Pill(color = colors.card, border = colors.hairBorder) {
                entry.journalColor?.let { Dot(HabitColors.forPalette(it, colors.isDark).color) }
                Name(journal)
            }
        }
    }
}

@Composable
private fun PromptQuote(prompt: String) {
    val colors = HpTheme.colors
    BasicText(
        text = prompt,
        modifier = Modifier
            .padding(bottom = 14.dp)
            .promptBar(colors.accent)
            .padding(start = 14.dp, top = 8.dp, end = 12.dp, bottom = 8.dp),
        style = HpType.body(
            sizeSp = 15f,
            weight = FontWeight.SemiBold,
            color = colors.muted,
            lineHeightMultiple = 1.45f,
        ).forName(prompt),
    )
}

/** The accent line at the left of a prompt. */
internal fun Modifier.promptBar(color: Color): Modifier =
    drawBehind { drawRect(color = color, size = Size(width = PROMPT_BAR.toPx(), height = size.height)) }

@Composable
private fun LinksAndTags(entry: EntryView, actions: EntryActions) {
    val link = entry.link
    if (link == null && entry.tags.isEmpty()) return
    FlowRow(
        modifier = Modifier.padding(top = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (link != null) LinkChip(link = link, onClick = { actions.onLink(link.link) })
        for (tag in entry.tags) {
            val spoken = stringResource(R.string.journal_filter_tag, tag)
            PressPill(spoken = spoken, onClick = { actions.onTag(tag) }) {
                BasicText(
                    text = stringResource(R.string.journal_tag, tag),
                    style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = HpTheme.colors.accentText),
                )
            }
        }
    }
}

@Composable
private fun LinkChip(link: LinkedName, onClick: () -> Unit) {
    val opens = link.link is JournalLink.ToHabit
    val words = if (opens) R.string.journal_open_named else R.string.journal_filter_by
    PressPill(spoken = stringResource(words, link.name), onClick = onClick) {
        Dot(HabitColors.forPalette(link.color.palette, HpTheme.colors.isDark).color)
        Name(link.name)
    }
}

@Composable
private fun Source(source: String) {
    val colors = HpTheme.colors
    Row(modifier = Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(colors.accent)
        BasicText(
            text = stringResource(R.string.journal_added_via, source),
            style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.muted),
        )
    }
}

/** A pill that is a button, at least 48 dp high around what is drawn. */
@Composable
private fun PressPill(spoken: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = HpTheme.colors
    Box(
        modifier = Modifier
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .hpPress(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Pill(color = colors.card, border = colors.hairBorder) { content() }
    }
}

@Composable
private fun Pill(color: Color, border: Color, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .background(color = color, shape = CircleShape)
            .border(width = 1.dp, color = border, shape = CircleShape)
            .defaultMinSize(minHeight = 34.dp)
            .hpInsideEdge()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(8.dp).background(color, CircleShape))
    Spacer(Modifier.width(7.dp))
}

@Composable
private fun Name(name: String) {
    BasicText(
        text = name,
        style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = HpTheme.colors.ink).forName(name),
    )
}
