package com.habitspen.feature.journal.writer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.feature.journal.R

private const val SIDE_SHARE = 0.28f
private const val SIDE_SP = 16f
private val SIDE_MIN = 68.dp

/** Low enough that **Cancel** at the largest text still fits its side of a 320 dp phone. */
private val SIDE_MIN_TEXT = 6.sp

/** The painted part of **Add**, for the test of its size. */
internal const val SAVE_PILL = "writer-save-pill"

/** **Cancel**, the journal's pill and **Add** or **Save**, over a hairline. */
@Composable
internal fun WriterHeader(state: WriterUiState, onEvent: (WriterEvent) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(modifier = Modifier.padding(start = 12.dp, top = 10.dp, end = 14.dp, bottom = 10.dp)) {
            val side = max(a = SIDE_MIN, b = maxWidth * SIDE_SHARE)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CancelWord(width = side, onClick = { onEvent(WriterEvent.Cancel) })
                Box(modifier = Modifier.weight(1f).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                    state.journal?.let { journal ->
                        JournalPill(journal = journal, onClick = { onEvent(WriterEvent.Toggle(WriterPanel.JOURNAL)) })
                    }
                }
                SaveButton(
                    label = stringResource(if (state.isNew) R.string.journal_add else R.string.journal_save),
                    enabled = !state.isSaving,
                    width = side,
                    onClick = { onEvent(WriterEvent.Save) },
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(HpTheme.colors.line))
    }
}

@Composable
private fun CancelWord(width: Dp, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(width)
            .hpPress(onClick = onClick)
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        SideWord(
            text = stringResource(R.string.journal_cancel),
            weight = FontWeight.SemiBold,
            color = HpTheme.colors.muted,
        )
    }
}

@Composable
private fun JournalPill(journal: WriterJournal, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val spoken = stringResource(R.string.journal_pill_spoken, journal.name)
    Box(
        modifier = Modifier
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .hpPress(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(color = colors.card, shape = CircleShape)
                .border(width = 1.dp, color = colors.hairBorder, shape = CircleShape)
                .defaultMinSize(minHeight = 38.dp)
                .hpInsideEdge()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val dot = HabitColors.forPalette(journal.color, colors.isDark).color
            Box(Modifier.size(9.dp).background(dot, CircleShape))
            Spacer(Modifier.width(7.dp))
            BasicText(
                text = journal.name,
                modifier = Modifier.weight(1f, fill = false),
                style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = colors.ink).forName(journal.name),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(5.dp))
            HpIcon(icon = HpUiIcons.DOWN, size = 16.dp)
        }
    }
}

/** A pill as wide as its side of the header, painted inside the taller place that takes the touch. */
@Composable
private fun SaveButton(label: String, enabled: Boolean, width: Dp, onClick: () -> Unit) {
    val colors = HpTheme.colors
    Box(
        modifier = Modifier
            .width(width)
            .hpPress(onClick = onClick, enabled = enabled, pressedScale = 0.92f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .testTag(SAVE_PILL)
                .fillMaxWidth()
                .background(color = colors.reverse, shape = CircleShape)
                .defaultMinSize(minHeight = 42.dp)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            SideWord(text = label, weight = FontWeight.Bold, color = colors.reverseInk)
        }
    }
}

/** A word of the header, made smaller where large text would not fit. */
@Composable
private fun SideWord(text: String, weight: FontWeight, color: Color) {
    BasicText(
        text = text,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = SIDE_MIN_TEXT, maxFontSize = HpType.sp(SIDE_SP)),
        style = HpType.body(sizeSp = SIDE_SP, weight = weight, color = color),
    )
}
