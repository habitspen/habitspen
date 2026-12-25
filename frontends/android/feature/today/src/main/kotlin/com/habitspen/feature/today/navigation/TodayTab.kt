package com.habitspen.feature.today.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.habitspen.core.data.HabitStore
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.RoutineId
import com.habitspen.core.ui.OnNewNumber
import com.habitspen.feature.today.TodayEvent
import com.habitspen.feature.today.TodayMode
import com.habitspen.feature.today.TodayNavigation
import com.habitspen.feature.today.TodayNotice
import com.habitspen.feature.today.TodayScreen
import com.habitspen.feature.today.TodayViewModel
import com.habitspen.feature.today.menu.CreateMenu
import java.time.Clock
import java.time.LocalDate

/** Something Today wants said in a toast; the app owns the toast. */
public sealed interface TodayMessage {
    /** A tick was taken back with its note. */
    public data class Cleared(
        /** The habit's name. */
        val name: String,
        /** Brings the tick and the note back. */
        val undo: () -> Unit,
    ) : TodayMessage

    /** Everything due today is done. */
    public data class PerfectDay(
        /** Perfect days in a row, today included. */
        val streak: Int,
    ) : TodayMessage

    /** A limit or a rule refused a change. */
    public data class Refused(
        /** What refused it. */
        val problem: WriteProblem,
    ) : TodayMessage

    /** The phone couldn't write a change. */
    public data class Failed(
        /** True when it has no room left. */
        val storageFull: Boolean,
    ) : TodayMessage
}

/** Where Today leads, and where its messages go. */
public data class TodayLinks(
    /** Opens the editor for a new habit. */
    val onNewHabit: () -> Unit,
    /** Opens the editor for a new Routine. */
    val onNewRoutine: () -> Unit,
    /** Opens a Routine's editor. */
    val onEditRoutine: (String) -> Unit,
    /** Opens a habit's page. */
    val onOpenHabit: (String) -> Unit,
    /** Opens the Journal's composer. */
    val onWrite: (LocalDate) -> Unit,
    /** Shows a toast. */
    val onMessage: (TodayMessage) -> Unit,
    /**
     * Edit layout started, with what ends it, or is over (null). Meanwhile the tab isn't swiped away
     * and Back ends it.
     */
    val onMode: (leave: (() -> Unit)?) -> Unit,
)

/** A day the app asks Today to show. [number] grows with each asking, so the same day can be asked again. */
public data class DayRequest(
    /** The day. */
    val day: LocalDate,
    /** Which asking this is. */
    val number: Int,
)

/** Makes Today's state holder; [TodayTab] and [TodayOverlay] under one owner share it. */
public fun todayViewModelFactory(store: HabitStore, clock: Clock): ViewModelProvider.Factory = viewModelFactory {
    initializer { TodayViewModel(store = store, clock = clock) }
}

/**
 * The Today tab. Each new number in [returns] brings it back to today (a second tap on the tab), and
 * each new [openDay] shows that day.
 */
@Composable
public fun TodayTab(
    factory: ViewModelProvider.Factory,
    links: TodayLinks,
    returns: Int,
    navigationInset: Dp,
    modifier: Modifier = Modifier,
    openDay: DayRequest? = null,
) {
    val model: TodayViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    val latest by rememberUpdatedState(links)
    LifecycleStartEffect(model) {
        model.onEvent(TodayEvent.CameIntoView)
        onStopOrDispose {}
    }
    OnNewNumber(returns) { model.onEvent(TodayEvent.BackToToday) }
    // Kept, so that coming back from a page does not show an asked-for day a second time.
    var shownDay by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(openDay?.number) {
        if (openDay == null || openDay.number <= shownDay) return@LaunchedEffect
        shownDay = openDay.number
        model.onEvent(TodayEvent.PickDay(openDay.day))
    }
    val isEditing = state.mode == TodayMode.EDITING
    LaunchedEffect(isEditing) {
        latest.onMode(if (isEditing) ({ model.onEvent(TodayEvent.LeaveModes) }) else null)
    }
    val notice = state.notice
    LaunchedEffect(notice?.id) {
        if (notice == null) return@LaunchedEffect
        latest.onMessage(message(notice.notice) { model.onEvent(TodayEvent.UndoClear) })
        model.onEvent(TodayEvent.NoticeShown(notice.id))
    }
    val navigation = remember {
        TodayNavigation(
            onOpenHabit = { id: HabitId -> latest.onOpenHabit(id.value) },
            onNewHabit = { latest.onNewHabit() },
            onEditRoutine = { id: RoutineId -> latest.onEditRoutine(id.value) },
            onWrite = { latest.onWrite(it) },
        )
    }
    TodayScreen(
        state = state,
        onEvent = model::onEvent,
        navigation = navigation,
        navigationInset = navigationInset,
        modifier = modifier,
    )
}

/**
 * Today's Create menu. The app draws this over the tab bar. Each new number in [closeSheets] closes
 * it, when the app goes somewhere else.
 */
@Composable
public fun TodayOverlay(
    factory: ViewModelProvider.Factory,
    links: TodayLinks,
    navigationInset: Dp,
    closeSheets: Int = 0,
) {
    val model: TodayViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    val isOpen = state.mode == TodayMode.MENU
    val close = { model.onEvent(TodayEvent.LeaveModes) }
    // Only the menu: Edit layout is a way of looking at the tab, not something lying over it.
    OnNewNumber(closeSheets) { if (isOpen) close() }
    BackHandler(enabled = isOpen, onBack = close)
    CreateMenu(
        isOpen = isOpen,
        onClose = close,
        onNewRoutine = {
            close()
            links.onNewRoutine()
        },
        onNewHabit = {
            close()
            links.onNewHabit()
        },
        bottomInset = navigationInset,
    )
}

private fun message(notice: TodayNotice, undo: () -> Unit): TodayMessage = when (notice) {
    is TodayNotice.Cleared -> TodayMessage.Cleared(name = notice.name, undo = undo)
    is TodayNotice.Celebrated -> TodayMessage.PerfectDay(notice.streak)
    is TodayNotice.Refused -> TodayMessage.Refused(notice.problem)
    is TodayNotice.Failed -> TodayMessage.Failed(notice.storageFull)
}
