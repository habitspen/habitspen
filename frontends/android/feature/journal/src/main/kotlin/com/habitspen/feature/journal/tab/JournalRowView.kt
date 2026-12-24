package com.habitspen.feature.journal.tab

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.ui.journal.JournalPreviewText
import com.habitspen.core.ui.journal.moodLook
import com.habitspen.core.ui.journal.moodName

private const val PRESSED = 0.985f

/** Told each time an entry's row is composed, so a test can count (S3). */
internal val LocalEntryProbe = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** One entry of the list: the time and mood at the left, its words and what belongs to it beside them. */
@Composable
internal fun EntryRow(entry: EntryCard, onClick: () -> Unit, modifier: Modifier = Modifier) {
    LocalEntryProbe.current?.invoke(entry.id.value)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .hpPress(onClick = onClick, pressedScale = PRESSED)
            .padding(vertical = 14.dp),
    ) {
        TimeColumn(entry)
        Spacer(Modifier.width(HpSpace.S))
        Column(modifier = Modifier.weight(1f)) {
            Words(entry)
            Meta(entry)
        }
    }
}

@Composable
private fun TimeColumn(entry: EntryCard) {
    Column(
        modifier = Modifier.widthIn(min = 54.dp).padding(top = 2.dp),
    ) {
        BasicText(
            text = entry.time,
            style = HpType.body(sizeSp = 14f, weight = FontWeight.Medium, color = HpTheme.colors.muted, tabular = true),
            maxLines = 1,
        )
        val mood = entry.mood ?: return@Column
        val bar = moodLook(mood, HpTheme.colors.isDark).bar
        Spacer(Modifier.height(HpSpace.S))
        Box(Modifier.size(9.dp).background(color = bar, shape = CircleShape))
    }
}

@Composable
private fun Words(entry: EntryCard) {
    val colors = HpTheme.colors
    if (entry.title.isNotEmpty()) {
        BasicText(
            text = entry.title,
            style = HpType.display(
                sizeSp = 18f,
                weight = FontWeight.SemiBold,
                color = colors.ink,
                lineHeightMultiple = 1.25f,
            ).forName(entry.title),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(HpSpace.XS))
        Preview(entry.preview, sizeSp = 15.5f, isQuiet = true, maxLines = 2)
    } else {
        if (entry.prompt.isNotEmpty()) {
            BasicText(
                text = entry.prompt,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.SemiBold,
                    color = colors.accentText,
                    lineHeightMultiple = 1.35f,
                ).forName(entry.prompt),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(HpSpace.XS))
        }
        Preview(entry.preview, sizeSp = 16.5f, isQuiet = false, maxLines = 4)
    }
}

@Composable
private fun Preview(markdown: String, sizeSp: Float, isQuiet: Boolean, maxLines: Int) {
    val colors = HpTheme.colors
    JournalPreviewText(
        markdown = markdown,
        style = HpType.body(
            sizeSp = sizeSp,
            color = if (isQuiet) colors.muted else colors.ink,
            lineHeightMultiple = 1.45f,
        ).forName(markdown),
        maxLines = maxLines,
    )
}

/** "Good · Read · #evening · Work", and what wrote the entry behind an accent dot. */
@Composable
private fun Meta(entry: EntryCard) {
    val parts = listOfNotNull(entry.mood?.let { moodName(it) }, entry.habit, entry.routine) +
        entry.tags.map { "#$it" } +
        listOfNotNull(entry.journalName)
    val hasSource = entry.source.isNotEmpty()
    if (parts.isEmpty() && !hasSource) return
    val colors = HpTheme.colors
    val style = HpType.body(sizeSp = 14f, weight = FontWeight.Medium, color = colors.muted)
    FlowRow(
        modifier = Modifier.padding(top = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(HpSpace.XS),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (parts.isNotEmpty()) {
            val line = parts.joinToString(SEPARATED_BY)
            BasicText(text = line, style = style.forName(line))
            if (hasSource) BasicText(text = SEPARATOR, style = style)
        }
        if (hasSource) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(color = colors.accent, shape = CircleShape))
                Spacer(Modifier.width(5.dp))
                BasicText(text = entry.source, style = style.forName(entry.source))
            }
        }
    }
}

private const val SEPARATOR = "·"
private const val SEPARATED_BY = " · "
