package com.habitspen.feature.today

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.HpSurfaceButton
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.RoutineId
import com.habitspen.core.ui.download.DownloadBanner
import com.habitspen.core.ui.download.DownloadPlaceholder
import com.habitspen.core.ui.download.DownloadShape
import com.habitspen.core.ui.download.DownloadTitle
import com.habitspen.core.ui.download.LocalSyncNews
import com.habitspen.core.ui.tile.HabitTileActions
import com.habitspen.feature.today.grid.GridActions
import com.habitspen.feature.today.grid.TodayGrid
import com.habitspen.feature.today.header.TodayHeader
import com.habitspen.feature.today.menu.CreateButton
import com.habitspen.feature.today.menu.DoneButton
import com.habitspen.feature.today.routines.CarouselActions
import com.habitspen.feature.today.routines.RoutineCarousel
import java.time.LocalDate

private val SIDE = 18.dp
private val PILL_PADDING = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
private val CREATE_PADDING = PaddingValues(horizontal = 16.dp, vertical = 8.dp)

/** Where Today leads. */
@Immutable
internal class TodayNavigation(
    val onOpenHabit: (HabitId) -> Unit,
    val onNewHabit: () -> Unit,
    val onEditRoutine: (RoutineId) -> Unit,
    val onWrite: (LocalDate) -> Unit,
)

/** The Today tab. [navigationInset] is the system bar's height. */
@Composable
internal fun TodayScreen(
    state: TodayUiState,
    onEvent: (TodayEvent) -> Unit,
    navigation: TodayNavigation,
    navigationInset: Dp,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Outside the scroll: what scrolls away ends under the status bar, as in today's app.
                .statusBarsPadding()
                .verticalScroll(scroll)
                .padding(top = HpSpace.TAB_TOP_PADDING, bottom = 164.dp + navigationInset),
        ) {
            val news = LocalSyncNews.current
            if (news.updateRequired) UpdateRequiredCard(Modifier.padding(horizontal = SIDE).padding(bottom = 14.dp))
            TodayHeader(state = state, onEvent = onEvent, modifier = Modifier.padding(horizontal = SIDE))
            val arriving = news.arrivingRows
            // An account that isn't here yet isn't empty.
            if (arriving != null && state.empty == TodayEmpty.NO_HABITS) {
                StillArriving(rows = arriving)
            } else {
                if (arriving != null) {
                    DownloadBanner(
                        title = DownloadTitle.HISTORY,
                        rows = arriving,
                        modifier = Modifier.padding(start = SIDE, top = HpSpace.L, end = SIDE),
                    )
                }
                Day(state = state, onEvent = onEvent, navigation = navigation, scroll = scroll)
            }
        }
        val corner = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 96.dp + navigationInset)
        when (state.mode) {
            TodayMode.BROWSE ->
                CreateButton(isOpen = false, onClick = { onEvent(TodayEvent.OpenMenu) }, modifier = corner) { 0f }

            // The menu, drawn over the tab bar, has its own button.
            TodayMode.MENU -> Unit

            TodayMode.EDITING -> DoneButton(onClick = { onEvent(TodayEvent.LeaveModes) }, modifier = corner)
        }
    }
}

/** What stands below the week while a new phone has none of the account's habits yet. */
@Composable
private fun StillArriving(rows: Int) {
    DownloadBanner(
        title = DownloadTitle.DATA,
        rows = rows,
        modifier = Modifier.padding(start = SIDE, top = HpSpace.L, end = SIDE, bottom = HpSpace.XL),
    )
    DownloadPlaceholder(DownloadShape.TODAY, Modifier.padding(horizontal = SIDE))
}

/** The routines, the habits and **Write** of the day that is shown. */
@Composable
private fun Day(state: TodayUiState, onEvent: (TodayEvent) -> Unit, navigation: TodayNavigation, scroll: ScrollState) {
    if (state.routines.cards.isNotEmpty()) {
        Routines(state = state, onEvent = onEvent, navigation = navigation)
    }
    Habits(state = state, onEvent = onEvent, navigation = navigation, scroll = scroll)
    if (!state.isFuture && state.empty == null && state.grid.tiles.isNotEmpty()) {
        DayReveal(day = state.day, look = Unit, modifier = Modifier.padding(top = 36.dp)) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                WritePill(entries = state.entries, onClick = { navigation.onWrite(state.day) })
            }
        }
    }
}

@Composable
private fun Routines(state: TodayUiState, onEvent: (TodayEvent) -> Unit, navigation: TodayNavigation) {
    val log = rememberLogging(state = state, onEvent = onEvent)
    val leads by rememberUpdatedState(navigation)
    val actions = remember(log) {
        CarouselActions(onTick = { log.tick(it) }, onEdit = { leads.onEditRoutine(it) })
    }
    DayReveal(day = state.day, look = state.routines, modifier = Modifier.padding(top = HpSpace.XL)) {
        RoutineCarousel(
            routines = state.routines,
            day = state.day,
            isFuture = state.isFuture,
            actions = actions,
        )
    }
}

@Composable
private fun Habits(
    state: TodayUiState,
    onEvent: (TodayEvent) -> Unit,
    navigation: TodayNavigation,
    scroll: ScrollState,
) {
    val isEditing = state.mode == TodayMode.EDITING
    val write = Write(entries = state.entries) { navigation.onWrite(state.day) }
    val actions = rememberGridActions(state = state, onEvent = onEvent, navigation = navigation)
    DayReveal(day = state.day, look = state.grid to state.empty, modifier = Modifier.padding(top = HpSpace.XL)) {
        Column(modifier = Modifier.padding(horizontal = SIDE)) {
            HabitsHeading(
                showsEdit = state.grid.tiles.isNotEmpty() && !isEditing,
                onEdit = { onEvent(TodayEvent.EnterEditLayout) },
            )
            val empty = state.empty
            if (empty == null) {
                TodayGrid(
                    state = state,
                    isEditing = isEditing,
                    actions = actions,
                    scroll = scroll,
                    modifier = Modifier.padding(top = 14.dp),
                )
            } else {
                NoTiles(
                    empty = empty,
                    write = write.takeIf { !state.isFuture },
                    onNewHabit = navigation.onNewHabit,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

/** One set of actions for the screen's life: a new one would compose every Tile again (S3). */
@Composable
private fun rememberGridActions(
    state: TodayUiState,
    onEvent: (TodayEvent) -> Unit,
    navigation: TodayNavigation,
): GridActions {
    val log = rememberLogging(state = state, onEvent = onEvent)
    val send by rememberUpdatedState(onEvent)
    val leads by rememberUpdatedState(navigation)
    return remember(log) {
        GridActions(
            tile = HabitTileActions(
                onOpen = { leads.onOpenHabit(it) },
                onTick = { log.tick(it) },
                onSetValue = { habit, value -> log.setValue(habit, value) },
            ),
            onFoldGroup = { send(TodayEvent.FoldGroup(it)) },
            onFoldCompleted = { send(TodayEvent.FoldCompleted) },
            onEnterEditLayout = { send(TodayEvent.EnterEditLayout) },
            onArrange = { send(TodayEvent.Arrange(it)) },
            onStep = { habit, by -> send(TodayEvent.Step(habit = habit, by = by)) },
            onResize = { send(TodayEvent.Resize(it)) },
        )
    }
}

@Composable
private fun HabitsHeading(showsEdit: Boolean, onEdit: () -> Unit) {
    val colors = HpTheme.colors
    FlowRow(
        // As tall as the button, so hiding it doesn't move the Tiles.
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(space = 6.dp, alignment = Alignment.CenterVertically),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = stringResource(R.string.today_habits),
            maxLines = 1,
            style = HpType.display(
                sizeSp = 22f,
                weight = FontWeight.SemiBold,
                color = colors.ink,
                lineHeightMultiple = 1.2f,
            ),
        )
        if (showsEdit) {
            HpSurfaceButton(onClick = onEdit, haptic = null) {
                HpIcon(icon = HpUiIcons.LAYOUT, size = 19.dp, tint = colors.onSurfaceStrong)
                BasicText(
                    text = stringResource(R.string.today_edit_layout),
                    style = HpType.body(
                        weight = FontWeight.SemiBold,
                        color = colors.onSurfaceStrong,
                        lineHeightMultiple = 1.1f,
                    ),
                )
            }
        }
    }
}

@Composable
private fun NoTiles(empty: TodayEmpty, write: Write?, onNewHabit: () -> Unit, modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BasicText(
            text = stringResource(
                when (empty) {
                    TodayEmpty.NOTHING_SCHEDULED -> R.string.today_rest_day
                    TodayEmpty.NO_HABITS -> R.string.today_no_habits
                },
            ),
            style = HpType.body(
                sizeSp = 15f,
                weight = FontWeight.Medium,
                color = HpTheme.colors.muted,
                lineHeightMultiple = 1.4f,
                textAlign = TextAlign.Center,
            ),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(space = 10.dp, alignment = Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            HpPillButton(
                label = stringResource(R.string.today_create_habit),
                onClick = onNewHabit,
                leadingIcon = HpUiIcons.PLUS,
                reversed = true,
                haptic = null,
                minHeight = 40.dp,
                contentPadding = CREATE_PADDING,
            )
            if (write != null) WritePill(entries = write.entries, onClick = write.open)
        }
    }
}

/** **Write about today** as a day without Tiles shows it. */
private class Write(val entries: Int, val open: () -> Unit)

/** What a screen reader says of the pill while the day has [entries]. */
@Composable
private fun spokenEntries(entries: Int): String =
    pluralStringResource(id = R.plurals.today_write_spoken, count = entries, entries)

@Composable
private fun WritePill(entries: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val write = stringResource(R.string.today_write)
    HpPillButton(
        label = if (entries == 0) write else stringResource(R.string.today_write_count, entries),
        spoken = if (entries == 0) null else spokenEntries(entries),
        onClick = onClick,
        modifier = modifier,
        primary = false,
        leadingIcon = HpUiIcons.PEN,
        haptic = null,
        minHeight = 40.dp,
        contentPadding = PILL_PADDING,
    )
}
