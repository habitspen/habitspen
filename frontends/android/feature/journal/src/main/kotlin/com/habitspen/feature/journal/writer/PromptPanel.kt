package com.habitspen.feature.journal.writer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.feature.journal.R

private val PROMPTS_HEIGHT = 250.dp

/** **Shuffle**, **My prompts** and every prompt from the one the list opens at. */
@Composable
internal fun PromptPanel(state: WriterUiState, onEvent: (WriterEvent) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val list = rememberLazyListState()
    val first = state.prompts.firstOrNull()
    LaunchedEffect(first) { list.scrollToItem(0) }
    Column(modifier = modifier.fillMaxWidth().height(PROMPTS_HEIGHT)) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SmallButton(
                spoken = stringResource(R.string.journal_shuffle_prompt),
                ground = colors.raised,
                edge = colors.raisedBorder,
                onClick = { onEvent(WriterEvent.Shuffle) },
            ) {
                HpIcon(icon = HpUiIcons.SHUFFLE, size = 15.dp, tint = colors.onSurfaceStrong)
                Spacer(Modifier.width(6.dp))
                SmallWords(stringResource(R.string.journal_shuffle), color = colors.onSurfaceStrong)
            }
            SmallButton(
                spoken = stringResource(R.string.journal_my_prompts),
                ground = colors.surface,
                edge = colors.hairBorder,
                onClick = { onEvent(WriterEvent.OpenPrompts) },
            ) {
                SmallWords(stringResource(R.string.journal_my_prompts), color = colors.muted)
            }
        }
        LazyColumn(state = list, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            itemsIndexed(state.prompts) { index, prompt ->
                if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
                PromptRow(prompt = prompt, isChosen = prompt == state.prompt) {
                    onEvent(WriterEvent.PickPrompt(prompt))
                }
            }
        }
    }
}

@Composable
private fun SmallButton(
    spoken: String,
    ground: androidx.compose.ui.graphics.Color,
    edge: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .hpPress(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(ground, CircleShape)
                .border(1.dp, edge, CircleShape)
                .hpInsideEdge()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
}

@Composable
private fun SmallWords(text: String, color: androidx.compose.ui.graphics.Color) {
    BasicText(text = text, style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = color))
}

@Composable
private fun PromptRow(prompt: String, isChosen: Boolean, onClick: () -> Unit) {
    val colors = HpTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { selected = isChosen }
            .hpPress(onClick = onClick)
            .defaultMinSize(minHeight = 44.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = prompt,
            modifier = Modifier.weight(1f),
            style = HpType.body(
                sizeSp = 14.5f,
                weight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                color = if (isChosen) colors.accentText else colors.ink,
            ).forName(prompt),
        )
        if (isChosen) {
            Spacer(Modifier.width(8.dp))
            HpIcon(icon = HpUiIcons.CHECK, size = 16.dp, tint = colors.accentText)
        }
    }
}
