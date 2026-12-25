package com.habitspen.feature.tiles.tab

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpCircleButton
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.HpSegmented
import com.habitspen.core.designsystem.controls.HpSlidePager
import com.habitspen.core.designsystem.controls.rememberHpSlideController
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTabHeader
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.domain.limits.MAX_ACTIVE_HABITS
import com.habitspen.core.domain.limits.MAX_ROUTINES
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.ui.download.DownloadBanner
import com.habitspen.core.ui.download.DownloadTitle
import com.habitspen.core.ui.download.LocalSyncNews
import com.habitspen.feature.tiles.R

private const val FADE_MS = 180

/** Room the floating **Move to a group** button takes over the list. */
private val MOVE_BUTTON_ROOM = 72.dp

// As today's app: the list ends 44 dp above the bar, and the move button floats 14 dp over it.
private val SCROLL_TAIL = 32.dp
private val MOVE_BUTTON_LIFT = 2.dp
private val MOVE_PADDING = PaddingValues(horizontal = 24.dp, vertical = 12.dp)

/** What the tab asks its host to do. */
internal data class TilesActions(
    val onNewHabit: () -> Unit,
    val onNewRoutine: () -> Unit,
    val onEditHabit: (String) -> Unit,
    val onEditRoutine: (String) -> Unit,
    val onOpenHistory: (String) -> Unit,
    val onRefused: (WriteProblem) -> Unit,
)

/** The Tiles tab without its sheets, which sit over the tab bar (`habits_screen.dart`). */

@Composable
internal fun TilesContent(
    state: TilesUiState,
    onEvent: (TilesEvent) -> Unit,
    actions: TilesActions,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val grouping = state.mode == TilesMode.GROUPING
    Box(modifier = modifier.fillMaxSize()) {
        if (state.ready) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        top = HpSpace.TAB_TOP_PADDING,
                        bottom = bottomInset + SCROLL_TAIL + if (grouping) MOVE_BUTTON_ROOM else 0.dp,
                    ),
            ) {
                TilesHeader(state = state, actions = actions)
                Panes(state = state, onEvent = onEvent, actions = actions)
                TodayTimeline(
                    stops = state.timeline,
                    onTick = { onEvent(TilesEvent.Tick(it.look.id)) },
                    modifier = Modifier.padding(horizontal = HpSpace.TAB_PADDING).padding(top = HpSpace.XL),
                )
            }
        }
        MoveButton(
            count = if (grouping && state.segment == TilesSegment.HABITS) state.selected.size else 0,
            onClick = { onEvent(TilesEvent.AskMove) },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + MOVE_BUTTON_LIFT),
        )
    }
}

/** "Tiles.", the active habit count and the raised **+**, which follows the segment. */
@Composable
private fun TilesHeader(state: TilesUiState, actions: TilesActions) {
    val habits = state.segment == TilesSegment.HABITS
    val add = {
        when {
            habits && state.activeCount >= MAX_ACTIVE_HABITS ->
                actions.onRefused(LimitRefusal.ActiveHabits(LimitRefusal.Action.ADD))

            habits -> actions.onNewHabit()

            state.routines.size >= MAX_ROUTINES -> actions.onRefused(LimitRefusal.Routines)

            else -> actions.onNewRoutine()
        }
    }
    val label = stringResource(if (habits) R.string.tiles_habit_new_title else R.string.tiles_routine_new_title)
    HpTabHeader(
        title = { HpPageTitle(title = stringResource(R.string.tiles_title)) },
        modifier = Modifier.padding(horizontal = HpSpace.TAB_PADDING),
        trailing = {
            HpCircleButton(
                icon = HpUiIcons.PLUS,
                contentDescription = label,
                onClick = add,
                modifier = Modifier.padding(start = HpSpace.M),
                diameter = 44.dp,
                iconSize = 22.dp,
                raised = true,
            )
        },
        subtitle = {
            BasicText(
                text = pluralStringResource(
                    id = R.plurals.tiles_active_habits,
                    count = state.activeCount,
                    state.activeCount,
                ),
                style = HpType.body(
                    sizeSp = 14f,
                    color = HpTheme.colors.muted,
                    lineHeightMultiple = HpType.INHERITED_LINE,
                ),
            )
        },
    )
}

/** Habits | Routines, side by side under the pill that follows the finger. */
@Composable
private fun Panes(state: TilesUiState, onEvent: (TilesEvent) -> Unit, actions: TilesActions) {
    val pager = rememberHpSlideController<TilesSegment>()
    val segment by rememberUpdatedState(state.segment)
    val habits = stringResource(R.string.tiles_habits)
    val routines = stringResource(R.string.tiles_routines)
    val haptics = HpTheme.haptics
    val show = { next: TilesSegment ->
        if (next != segment) {
            haptics.light()
            onEvent(TilesEvent.Show(next))
        }
    }
    HpSegmented(
        options = listOf(habits, routines),
        selectedIndex = state.segment.ordinal,
        onSelect = { show(TilesSegment.entries[it]) },
        modifier = Modifier.padding(horizontal = HpSpace.TAB_PADDING).padding(top = HpSpace.L),
        position = { pager.state?.let { it.shown.ordinal + it.t } ?: segment.ordinal.toFloat() },
        large = true,
        descriptions = listOf(
            stringResource(R.string.tiles_segment_count, habits, state.activeCount),
            stringResource(R.string.tiles_segment_count, routines, state.routines.size),
        ),
    )
    LocalSyncNews.current.arrivingRows?.let { rows ->
        DownloadBanner(
            title = DownloadTitle.DATA,
            rows = rows,
            modifier = Modifier.padding(horizontal = HpSpace.TAB_PADDING).padding(top = HpSpace.L),
        )
    }
    HpSlidePager(
        current = state.segment,
        prev = { if (it == TilesSegment.ROUTINES) TilesSegment.HABITS else null },
        next = { if (it == TilesSegment.HABITS) TilesSegment.ROUTINES else null },
        compare = { a, b -> a.compareTo(b) },
        onSettled = show,
        modifier = Modifier.padding(top = HpSpace.L),
        controller = pager,
        yieldAtEdges = true,
        swipeEnabled = state.mode == TilesMode.BROWSE,
        keptPages = TilesSegment.entries,
    ) { pane ->
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = HpSpace.TAB_PADDING)) {
            when (pane) {
                TilesSegment.HABITS -> HabitsPane(state = state, onEvent = onEvent, actions = actions)
                TilesSegment.ROUTINES -> RoutinesPane(state = state, actions = actions)
            }
        }
    }
}

@Composable
private fun MoveButton(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val motion = HpTheme.motion
    AnimatedVisibility(
        visible = count > 0,
        modifier = modifier,
        enter = fadeIn(motion.motionTween(durationMs = FADE_MS)),
        exit = fadeOut(motion.motionTween(durationMs = FADE_MS)),
    ) {
        HpPillButton(
            label = pluralStringResource(R.plurals.tiles_move_selected, count, count),
            onClick = onClick,
            primary = false,
            reversed = true,
            minHeight = 52.dp,
            contentPadding = MOVE_PADDING,
        )
    }
}
