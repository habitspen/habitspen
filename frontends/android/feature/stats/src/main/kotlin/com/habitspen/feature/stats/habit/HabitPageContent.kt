package com.habitspen.feature.stats.habit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.hpSideInsets
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpBackdropFill
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.ui.ToastWords
import com.habitspen.core.ui.page.BackPill
import com.habitspen.feature.stats.R
import kotlinx.coroutines.launch
import java.time.LocalDate

private const val FADE_MS = 220
private const val CALENDAR_KEY = "calendar"

// The way back, the head and the tiles come before the calendar.
private const val CALENDAR_AT = 3

/** Where the page leads, and where its messages go. */
internal class HabitPageActions(
    val edit: () -> Unit,
    val write: () -> Unit,
    val editEntry: (String) -> Unit,
    val openDay: (LocalDate) -> Unit,
    val say: (ToastWords) -> Unit,
)

/** The way back: what it says and what TalkBack says, and what it does. */
internal class HabitBack(val label: Int, val spoken: Int, val go: () -> Unit)

/** The page of one habit (H-01..H-05). */
@Composable
internal fun HabitPageContent(
    state: HabitPageUiState,
    onEvent: (HabitPageEvent) -> Unit,
    actions: HabitPageActions,
    back: HabitBack,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        HpBackdropFill()
        val frame = Modifier.fillMaxSize().statusBarsPadding().hpSideInsets().imePadding()
        when (state) {
            HabitPageUiState.Reading -> Column(modifier = frame.padding(HpSpace.TAB_PADDING)) { WayBack(back) }
            HabitPageUiState.Deleted -> Deleted(back = back, modifier = frame)
            is HabitPageUiState.Shown -> Page(state, onEvent, actions, back, frame)
        }
    }
}

@Composable
private fun WayBack(back: HabitBack) {
    BackPill(label = stringResource(back.label), spoken = stringResource(back.spoken), onClick = back.go)
}

@Composable
private fun Deleted(back: HabitBack, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = HpSpace.TAB_PADDING, vertical = HpSpace.L),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        WayBack(back)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .hpSurface(HpTheme.colors, 28.dp, HpTheme.colors.card)
                .hpInsideEdge()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(HpSpace.L),
        ) {
            BasicText(
                text = stringResource(R.string.habit_deleted),
                style = HpType.display(sizeSp = 22f, color = HpTheme.colors.ink, textAlign = TextAlign.Center),
            )
            HpPillButton(
                label = stringResource(R.string.habit_back),
                onClick = back.go,
                reversed = true,
                compact = true,
            )
        }
    }
}

@Composable
private fun Page(
    state: HabitPageUiState.Shown,
    onEvent: (HabitPageEvent) -> Unit,
    actions: HabitPageActions,
    back: HabitBack,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState()
    val fade = rememberFade(state.hasArrived)
    val showDay = rememberShowDay(list, onEvent)
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = modifier,
        state = list,
        contentPadding = PaddingValues(
            start = HpSpace.TAB_PADDING,
            end = HpSpace.TAB_PADDING,
            top = HpSpace.L,
            // With the 16 dp under the last card this is today's 40.
            bottom = 24.dp + bottom,
        ),
    ) {
        item(key = "way") { TopRow(back = back, onEdit = actions.edit) }
        item(key = "head") { HabitHead(header = state.header, onRestore = { onEvent(HabitPageEvent.Restore) }) }
        item(key = "tiles") { HabitTiles(header = state.header, figures = state.figures) }
        if (state.hasArrived) {
            cards(state = state, onEvent = onEvent, actions = actions, showDay = showDay, fade = fade)
        }
    }
}

private fun LazyListScope.cards(
    state: HabitPageUiState.Shown,
    onEvent: (HabitPageEvent) -> Unit,
    actions: HabitPageActions,
    showDay: (LocalDate) -> Unit,
    fade: () -> Float,
) {
    val faded = Modifier.graphicsLayer { alpha = fade() }
    item(key = CALENDAR_KEY) {
        HabitCalendarCard(state = state, onEvent = onEvent, onOpenDay = actions.openDay, modifier = faded)
    }
    item(key = "completion") {
        CompletionCard(header = state.header, completion = state.completion, modifier = faded)
    }
    notesCard(state = state, onPick = showDay, modifier = faded)
    entriesCard(state = state, actions = actions, modifier = faded)
}

@Composable
private fun TopRow(back: HabitBack, onEdit: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        WayBack(back)
        HpPillButton(
            label = stringResource(R.string.habit_edit),
            onClick = onEdit,
            leadingIcon = HpUiIcons.PEN,
            reversed = true,
            minHeight = 44.dp,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}

/** How see-through the cards are: they fade in once, when they are first built. */
@Composable
private fun rememberFade(hasArrived: Boolean): () -> Float {
    var target by remember { mutableStateOf(if (hasArrived) 1f else 0f) }
    LaunchedEffect(hasArrived) { if (hasArrived) target = 1f }
    val alpha by animateFloatAsState(
        targetValue = target,
        animationSpec = HpTheme.motion.fade(durationMs = FADE_MS),
        label = "CardsFade",
    )
    return { alpha }
}

/** A note opens its day on this page's calendar and brings the calendar into view. */
@Composable
private fun rememberShowDay(list: LazyListState, onEvent: (HabitPageEvent) -> Unit): (LocalDate) -> Unit {
    val scope = rememberCoroutineScope()
    val isStill = HpTheme.motion.level != MotionLevel.FULL
    return { day ->
        onEvent(HabitPageEvent.ShowDay(day))
        scope.launch {
            if (isStill) list.scrollToItem(CALENDAR_AT) else list.animateScrollToItem(CALENDAR_AT)
        }
    }
}
