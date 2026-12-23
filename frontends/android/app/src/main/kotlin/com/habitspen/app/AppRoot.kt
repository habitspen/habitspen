package com.habitspen.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.habitspen.app.cannotopen.CannotOpenScreen
import com.habitspen.app.launch.HpLaunchIntro
import com.habitspen.app.navigation.HomeKey
import com.habitspen.app.navigation.SheetSceneStrategy
import com.habitspen.app.navigation.appNavSavedStateConfig
import com.habitspen.app.notyet.NotYetTabScreen
import com.habitspen.app.notyet.SettingsTestCardScreen
import com.habitspen.app.shell.HomeShell
import com.habitspen.app.shell.HomeTab
import com.habitspen.app.shell.hpBottomBarClearance
import com.habitspen.app.theme.ThemeCrossDissolve
import com.habitspen.app.trial.TrialEvent
import com.habitspen.app.trial.TrialScreen
import com.habitspen.app.trial.TrialViewModel
import com.habitspen.core.designsystem.controls.HpToastHost
import com.habitspen.core.designsystem.controls.HpToastState
import com.habitspen.core.designsystem.controls.rememberHpToastState
import com.habitspen.core.designsystem.motion.rememberHpHaptics
import com.habitspen.core.designsystem.motion.rememberHpMotion
import com.habitspen.core.designsystem.theme.HpBackdrop
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.ui.refusalText
import com.habitspen.core.ui.saveFailedText
import com.habitspen.feature.tiles.navigation.EditorOutcome
import com.habitspen.feature.tiles.navigation.HabitEditorKey
import com.habitspen.feature.tiles.navigation.RoutineEditorKey
import com.habitspen.feature.tiles.navigation.TilesLinks
import com.habitspen.feature.tiles.navigation.TilesMessage
import com.habitspen.feature.tiles.navigation.TilesOverlay
import com.habitspen.feature.tiles.navigation.TilesTab

private const val REVEAL_START_SCALE = 0.985f

/** Adds the features' entries to the back stack. */
internal fun interface FeatureEntries {
    fun addTo(scope: EntryProviderScope<NavKey>, onDone: (EditorOutcome) -> Unit, onHistory: () -> Unit)
}

/**
 * What the features offer the app. It is made outside composition, where the store may be handed on
 * (HP10): [tiles] makes the Tiles tab's state holder and [entries] adds the editors.
 */
internal class Features(val tiles: ViewModelProvider.Factory, val entries: FeatureEntries)

/**
 * Root composable hosted by [MainActivity]: applies [HpTheme], [ThemeCrossDissolve], Navigation 3
 * [NavDisplay] with [SheetSceneStrategy], cold-start [HpLaunchIntro], and root [HpToastHost].
 */
@Composable
internal fun AppRoot(
    state: AppUiState,
    playColdIntro: Boolean,
    onColdIntroFinished: () -> Unit,
    onEvent: (AppEvent) -> Unit,
    trialViewModel: TrialViewModel,
    features: Features,
    modifier: Modifier = Modifier,
) {
    val motion = rememberHpMotion(reduceMotion = state.reduceMotion)
    val haptics = rememberHpHaptics(enabled = state.haptics)
    val toastState = rememberHpToastState()
    ToastRequests(request = state.toast, toastState = toastState, onEvent = onEvent)

    var showIntro by remember { mutableStateOf(playColdIntro) }
    var revealProgress by remember { mutableFloatStateOf(if (playColdIntro) 0f else 1f) }

    HpTheme(
        theme = state.theme,
        accent = state.accent,
        motion = motion,
        haptics = haptics,
        celebrations = state.celebrations,
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            ThemeCrossDissolve(theme = state.theme, accent = state.accent) { activeTheme, activeAccent ->
                HpTheme(
                    theme = activeTheme,
                    accent = activeAccent,
                    motion = motion,
                    haptics = haptics,
                    celebrations = state.celebrations,
                ) {
                    HpBackdrop {
                        AppModeBody(
                            state = state,
                            onEvent = onEvent,
                            trialViewModel = trialViewModel,
                            features = features,
                            revealProvider = { revealProgress },
                        )
                    }
                }
            }

            if (showIntro && state.screenMode !is AppScreenMode.Opening) {
                HpLaunchIntro(
                    onRevealProgress = { revealProgress = it },
                    onDone = {
                        showIntro = false
                        revealProgress = 1f
                        onColdIntroFinished()
                    },
                )
            }

            HpToastHost(
                state = toastState,
                hasBottomBar = state.screenMode is AppScreenMode.Home,
            )
        }
    }
}

/** Shows the message the ViewModel asks for. An archived habit's toast offers Undo. */
@Composable
private fun ToastRequests(request: AppToastRequest?, toastState: HpToastState, onEvent: (AppEvent) -> Unit) {
    val text = request?.let { toastText(it.kind) }
    val undo = stringResource(R.string.app_toast_undo)
    LaunchedEffect(request?.id) {
        val asked = request ?: return@LaunchedEffect
        val action = undoFor(asked.kind, onEvent)
        toastState.show(
            text = text.orEmpty(),
            actionLabel = if (action != null) undo else null,
            onAction = action,
        )
        onEvent(AppEvent.ConsumeToast(asked.id))
    }
}

/** What **Undo** on this toast does, or null where it offers none. */
private fun undoFor(kind: AppToastKind, onEvent: (AppEvent) -> Unit): (() -> Unit)? {
    val archived = ((kind as? AppToastKind.Editor)?.outcome as? EditorOutcome.HabitArchived)?.habit
    if (archived != null) return { onEvent(AppEvent.UndoArchive(archived)) }
    return ((kind as? AppToastKind.Tiles)?.message as? TilesMessage.Cleared)?.undo
}

@Composable
private fun AppModeBody(
    state: AppUiState,
    onEvent: (AppEvent) -> Unit,
    trialViewModel: TrialViewModel,
    features: Features,
    revealProvider: () -> Float,
) {
    when (val mode = state.screenMode) {
        AppScreenMode.Opening -> Unit

        is AppScreenMode.CannotOpen -> CannotOpenScreen(
            problem = mode.problem,
            onTryAgain = { onEvent(AppEvent.TryAgain) },
        )

        AppScreenMode.Home -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = REVEAL_START_SCALE + (1f - REVEAL_START_SCALE) * revealProvider()
                        scaleX = s
                        scaleY = s
                    },
            ) {
                HomeNavHost(
                    state = state,
                    onEvent = onEvent,
                    trialViewModel = trialViewModel,
                    features = features,
                )
            }
        }
    }
}

@Composable
private fun HomeNavHost(
    state: AppUiState,
    onEvent: (AppEvent) -> Unit,
    trialViewModel: TrialViewModel,
    features: Features,
) {
    val backStack = rememberNavBackStack(configuration = appNavSavedStateConfig, HomeKey)
    val sheetStrategy = remember { SheetSceneStrategy<NavKey>() }
    // Only one editor at a time, also after a double tap.
    val open = { key: NavKey -> if (backStack.lastOrNull() == HomeKey) backStack.add(key) }
    val done = { outcome: EditorOutcome ->
        if (backStack.size > 1) backStack.removeLastOrNull()
        onEvent(AppEvent.EditorDone(outcome))
    }
    NavDisplay(
        backStack = backStack,
        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
        sceneStrategies = listOf(sheetStrategy),
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<HomeKey> {
                HomeShell(
                    onReselectToday = { trialViewModel.onEvent(TrialEvent.RefreshToday) },
                    overlay = { TilesOverlay(factory = features.tiles) },
                ) { tab, isShown ->
                    HomeTabContent(tab = tab, state = state, onEvent = onEvent, trialViewModel = trialViewModel) {
                        TilesTab(
                            factory = features.tiles,
                            links = tilesLinks(open = { open(it) }, onEvent = onEvent),
                            isShown = isShown,
                            bottomInset = hpBottomBarClearance(),
                        )
                    }
                }
            }
            features.entries.addTo(this, onDone = done, onHistory = { onEvent(AppEvent.ShowNotYetToast) })
        },
    )
}

@Composable
private fun HomeTabContent(
    tab: HomeTab,
    state: AppUiState,
    onEvent: (AppEvent) -> Unit,
    trialViewModel: TrialViewModel,
    tiles: @Composable () -> Unit,
) {
    when (tab) {
        HomeTab.TODAY -> TrialScreen(viewModel = trialViewModel, bottomInset = hpBottomBarClearance())

        HomeTab.TILES -> tiles()

        HomeTab.JOURNAL -> NotYetTabScreen(
            title = stringResource(R.string.app_tab_journal),
            bottomInset = hpBottomBarClearance(),
        )

        HomeTab.STATS -> NotYetTabScreen(
            title = stringResource(R.string.app_tab_stats),
            bottomInset = hpBottomBarClearance(),
        )

        HomeTab.SETTINGS -> SettingsTestCardScreen(
            state = state,
            onEvent = onEvent,
            bottomInset = hpBottomBarClearance(),
        )
    }
}

/** Where the Tiles tab leads. */
private fun tilesLinks(open: (NavKey) -> Unit, onEvent: (AppEvent) -> Unit): TilesLinks = TilesLinks(
    onNewHabit = { open(HabitEditorKey()) },
    onNewRoutine = { open(RoutineEditorKey()) },
    onEditHabit = { open(HabitEditorKey(it)) },
    onEditRoutine = { open(RoutineEditorKey(it)) },
    onOpenHistory = { onEvent(AppEvent.ShowNotYetToast) },
    onMessage = { onEvent(AppEvent.TilesSaid(it)) },
)

@Composable
private fun toastText(kind: AppToastKind): String = when (kind) {
    AppToastKind.NotYet -> stringResource(R.string.app_not_yet_body)
    AppToastKind.NoSample -> stringResource(R.string.app_toast_no_sample)
    is AppToastKind.Tiles -> tilesToastText(kind.message)
    is AppToastKind.Editor -> editorToastText(kind.outcome)
    is AppToastKind.Refused -> refusalText(kind.problem)
    is AppToastKind.Failed -> saveFailedText(kind.storageFull)
}

@Composable
private fun editorToastText(outcome: EditorOutcome): String = when (outcome) {
    EditorOutcome.Closed -> ""
    is EditorOutcome.HabitAdded -> stringResource(R.string.app_toast_added, outcome.name)
    EditorOutcome.HabitSaved -> stringResource(R.string.app_toast_habit_saved)
    is EditorOutcome.HabitArchived -> stringResource(R.string.app_toast_archived, outcome.name)
    is EditorOutcome.HabitDeleted -> stringResource(R.string.app_toast_deleted, outcome.name)
    is EditorOutcome.RoutineAdded -> stringResource(R.string.app_toast_added, outcome.name)
    EditorOutcome.RoutineSaved -> stringResource(R.string.app_toast_routine_saved)
    is EditorOutcome.RoutineDeleted -> stringResource(R.string.app_toast_deleted, outcome.name)
}
