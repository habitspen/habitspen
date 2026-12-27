package com.habitspen.feature.journal.writer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.Mood
import com.habitspen.core.ui.journal.moodName
import com.habitspen.feature.journal.R

private const val OPEN_MS = 260
private const val CLOSE_MS = 200
private const val CHANGE_MS = 180
private val PANEL_HEIGHT = 250.dp
internal const val CHIP_PANEL = "writer-chips"

/** What the panels need beside the state: the cursor's `#` and the calendar. */
internal data class PanelActions(
    val onEvent: (WriterEvent) -> Unit,
    val onHash: () -> Unit,
    val onPickDate: () -> Unit,
)

/** The open panel above the toolbar; it grows out of it and goes back into it. */
@Composable
internal fun PanelReveal(
    state: WriterUiState,
    onEvent: (WriterEvent) -> Unit,
    onHash: () -> Unit,
    onPickDate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = HpTheme.motion
    // The one that was open stays drawn while it closes.
    var shown by remember { mutableStateOf(state.panel) }
    if (state.panel != WriterPanel.NONE) shown = state.panel
    AnimatedVisibility(
        visible = state.panel != WriterPanel.NONE,
        modifier = modifier,
        enter = expandVertically(motion.slide<IntSize>(OPEN_MS), expandFrom = Alignment.Top) +
            fadeIn(motion.fade(OPEN_MS, HpEasing.EaseOut)),
        exit = shrinkVertically(motion.slide<IntSize>(CLOSE_MS), shrinkTowards = Alignment.Top) +
            fadeOut(motion.fade(CLOSE_MS, HpEasing.EaseOut)),
    ) {
        Column(modifier = Modifier.fillMaxWidth().background(HpTheme.colors.card)) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(HpTheme.colors.line))
            Crossfade(targetState = shown, animationSpec = motion.fade(CHANGE_MS), label = "WriterPanel") { panel ->
                Panel(panel = panel, state = state, actions = PanelActions(onEvent, onHash, onPickDate))
            }
        }
    }
}

@Composable
private fun Panel(panel: WriterPanel, state: WriterUiState, actions: PanelActions) {
    when (panel) {
        WriterPanel.NONE -> Unit
        WriterPanel.MORE -> Wrapped { MoreChoices(state, actions) }
        WriterPanel.MOOD -> Wrapped { MoodChoices(state.mood, actions.onEvent) }
        WriterPanel.LINK -> Wrapped { LinkChoices(state, actions.onEvent) }
        WriterPanel.JOURNAL -> Wrapped { JournalPills(state, actions.onEvent) }
        WriterPanel.DATE -> Wrapped { DatePills(state, actions) }
        WriterPanel.PROMPT -> PromptPanel(state = state, onEvent = actions.onEvent)
    }
}

/** Choices that wrap onto lines and scroll when there are many. */
@Composable
private fun Wrapped(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = PANEL_HEIGHT)
            .testTag(CHIP_PANEL)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun MoreChoices(state: WriterUiState, actions: PanelActions) {
    val open = { panel: WriterPanel -> actions.onEvent(WriterEvent.Toggle(panel)) }
    MoreChip(HpHabitIcons.SMILE, stringResource(R.string.journal_more_mood), isOn = state.mood != null) {
        open(WriterPanel.MOOD)
    }
    MoreChip(HpUiIcons.LINK, stringResource(R.string.journal_more_link), isOn = state.link != null) {
        open(WriterPanel.LINK)
    }
    MoreChip(HpHabitIcons.LIGHTBULB, stringResource(R.string.journal_more_prompt), isOn = state.prompt.isNotEmpty()) {
        open(WriterPanel.PROMPT)
    }
    MoreChip(
        icon = HpUiIcons.HASH,
        label = stringResource(R.string.journal_more_tag),
        isOn = false,
        spoken = stringResource(R.string.journal_insert_hashtag),
        onClick = actions.onHash,
    )
}

@Composable
private fun MoodChoices(picked: Mood?, onEvent: (WriterEvent) -> Unit) {
    for (mood in Mood.entries) {
        val name = moodName(mood)
        MoodPill(mood = mood, name = name, isPicked = mood == picked) {
            onEvent(WriterEvent.PickMood(mood.takeIf { it != picked }))
        }
    }
    if (picked != null) {
        PanelPill(label = stringResource(R.string.journal_clear), isPicked = false) {
            onEvent(WriterEvent.PickMood(null))
        }
    }
}

@Composable
private fun LinkChoices(state: WriterUiState, onEvent: (WriterEvent) -> Unit) {
    PanelPill(label = stringResource(R.string.journal_none), isPicked = state.link == null) {
        onEvent(WriterEvent.PickLink(null))
    }
    for (choice in state.links) {
        val isPicked = choice.link == state.picked
        val dot = HabitColors.forPalette(choice.color.palette, HpTheme.colors.isDark).color
        PanelPill(label = choice.name, isPicked = isPicked, dot = dot) {
            onEvent(WriterEvent.PickLink(choice.link.takeIf { !isPicked }))
        }
    }
}

@Composable
private fun JournalPills(state: WriterUiState, onEvent: (WriterEvent) -> Unit) {
    for (journal in state.journals) {
        val isPicked = journal.id == state.journal?.id
        val dot = HabitColors.forPalette(journal.color, HpTheme.colors.isDark).color
        PanelPill(label = journal.name, isPicked = isPicked, dot = dot, hasCheck = isPicked) {
            onEvent(WriterEvent.PickJournal(journal.id))
        }
    }
}

@Composable
private fun DatePills(state: WriterUiState, actions: PanelActions) {
    val yesterday = state.today.minusDays(1)
    PanelPill(label = stringResource(R.string.journal_today), isPicked = state.day == state.today) {
        actions.onEvent(WriterEvent.PickDay(state.today))
    }
    PanelPill(label = stringResource(R.string.journal_yesterday), isPicked = state.day == yesterday) {
        actions.onEvent(WriterEvent.PickDay(yesterday))
    }
    val other = state.day != state.today && state.day != yesterday
    PanelPill(label = stringResource(R.string.journal_pick_date), isPicked = other, onClick = actions.onPickDate)
}
