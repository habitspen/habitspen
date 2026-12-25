package com.habitspen.feature.tiles.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.habitspen.core.data.HabitStore
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.ui.OnNewNumber
import com.habitspen.feature.tiles.tab.Noticed
import com.habitspen.feature.tiles.tab.TilesActions
import com.habitspen.feature.tiles.tab.TilesContent
import com.habitspen.feature.tiles.tab.TilesEvent
import com.habitspen.feature.tiles.tab.TilesMode
import com.habitspen.feature.tiles.tab.TilesNotice
import com.habitspen.feature.tiles.tab.TilesSheets
import com.habitspen.feature.tiles.tab.TilesViewModel
import java.time.Clock

/** Something the Tiles tab wants said in a toast; the app owns the toast. */
public sealed interface TilesMessage {
    /** Habits moved into [group], or out of their Groups for null. */
    public data class Moved(
        /** How many habits. */
        val count: Int,
        /** The Group's name. */
        val group: String?,
    ) : TilesMessage

    /** An archived habit came back. */
    public data class Restored(
        /** Its name. */
        val name: String,
    ) : TilesMessage

    /** A Group was deleted; its habits stay. */
    public data class GroupDeleted(
        /** Its name. */
        val name: String,
    ) : TilesMessage

    /** A tick was taken back with its note. */
    public data class Cleared(
        /** The habit's name. */
        val name: String,
        /** Brings the tick and the note back. */
        val undo: () -> Unit,
    ) : TilesMessage

    /** A limit or a rule refused a change. */
    public data class Refused(
        /** What refused it. */
        val problem: WriteProblem,
    ) : TilesMessage

    /** The phone couldn't write a change. */
    public data class Failed(
        /** True when it has no room left. */
        val storageFull: Boolean,
    ) : TilesMessage
}

/** Where the Tiles tab leads, and where its messages go. */
public data class TilesLinks(
    /** Opens the editor for a new habit. */
    val onNewHabit: () -> Unit,
    /** Opens the editor for a new Routine. */
    val onNewRoutine: () -> Unit,
    /** Opens a habit's editor. */
    val onEditHabit: (String) -> Unit,
    /** Opens a Routine's editor. */
    val onEditRoutine: (String) -> Unit,
    /** Opens an archived habit's page. */
    val onOpenHistory: (String) -> Unit,
    /** Shows a toast. */
    val onMessage: (TilesMessage) -> Unit,
    /**
     * Group mode or Reorder started, with what ends it, or is over (null). Meanwhile the tab isn't
     * swiped away and Back ends it.
     */
    val onMode: (leave: (() -> Unit)?) -> Unit,
)

/** Makes the tab's state holder; [TilesTab] and [TilesOverlay] under one owner share it. */
public fun tilesViewModelFactory(store: HabitStore, clock: Clock): ViewModelProvider.Factory = viewModelFactory {
    initializer { TilesViewModel(store = store, clock = clock, saved = createSavedStateHandle()) }
}

/** The Tiles tab. Group mode and Reorder end when it stops being [isShown]. */
@Composable
public fun TilesTab(
    factory: ViewModelProvider.Factory,
    links: TilesLinks,
    isShown: Boolean,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val model: TilesViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(model) {
        model.onEvent(TilesEvent.CameIntoView)
        onStopOrDispose {}
    }
    LaunchedEffect(isShown) {
        if (!isShown) model.onEvent(TilesEvent.LeaveModes)
    }
    val isBrowsing = state.mode == TilesMode.BROWSE
    LaunchedEffect(isBrowsing) {
        links.onMode(if (isBrowsing) null else ({ model.onEvent(TilesEvent.LeaveModes) }))
    }
    val notice: Noticed? = state.notice
    LaunchedEffect(notice?.id) {
        if (notice == null) return@LaunchedEffect
        links.onMessage(message(notice.notice) { model.onEvent(TilesEvent.UndoClear) })
        model.onEvent(TilesEvent.NoticeShown(notice.id))
    }
    TilesContent(
        state = state,
        onEvent = model::onEvent,
        actions = rememberActions(links),
        bottomInset = bottomInset,
        modifier = modifier,
    )
}

/** One set of actions for the tab's life: a new one each time would compose every row again (S3). */
@Composable
private fun rememberActions(links: TilesLinks): TilesActions {
    val latest by rememberUpdatedState(links)
    return remember {
        TilesActions(
            onNewHabit = { latest.onNewHabit() },
            onNewRoutine = { latest.onNewRoutine() },
            onEditHabit = { latest.onEditHabit(it) },
            onEditRoutine = { latest.onEditRoutine(it) },
            onOpenHistory = { latest.onOpenHistory(it) },
            onRefused = { latest.onMessage(TilesMessage.Refused(it)) },
        )
    }
}

/**
 * The tab's sheets and dialog. The app draws this over the tab bar. Each new number in
 * [closeSheets] closes what is open, when the app goes somewhere else.
 */
@Composable
public fun TilesOverlay(factory: ViewModelProvider.Factory, closeSheets: Int = 0) {
    val model: TilesViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    OnNewNumber(closeSheets) { model.onEvent(TilesEvent.CloseSheet) }
    TilesSheets(state = state, onEvent = model::onEvent)
}

private fun message(notice: TilesNotice, undo: () -> Unit): TilesMessage = when (notice) {
    is TilesNotice.Moved -> TilesMessage.Moved(count = notice.count, group = notice.group)
    is TilesNotice.Restored -> TilesMessage.Restored(notice.name)
    is TilesNotice.GroupDeleted -> TilesMessage.GroupDeleted(notice.name)
    is TilesNotice.Cleared -> TilesMessage.Cleared(name = notice.name, undo = undo)
    is TilesNotice.Refused -> TilesMessage.Refused(notice.problem)
    is TilesNotice.Failed -> TilesMessage.Failed(notice.storageFull)
}
