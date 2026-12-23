package com.habitspen.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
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
import com.habitspen.core.designsystem.controls.HpToastHost
import com.habitspen.core.designsystem.controls.HpToastState
import com.habitspen.core.designsystem.controls.rememberHpToastState
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.rememberHpHaptics
import com.habitspen.core.designsystem.motion.rememberHpMotion
import com.habitspen.core.designsystem.theme.HpBackdrop
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.ui.refusalText
import com.habitspen.core.ui.saveFailedText
import com.habitspen.feature.auth.navigation.Welcome
import com.habitspen.feature.tiles.navigation.EditorOutcome
import com.habitspen.feature.tiles.navigation.HabitEditorKey
import com.habitspen.feature.tiles.navigation.RoutineEditorKey
import com.habitspen.feature.tiles.navigation.TilesLinks
import com.habitspen.feature.tiles.navigation.TilesMessage
import com.habitspen.feature.tiles.navigation.TilesOverlay
import com.habitspen.feature.tiles.navigation.TilesTab
import com.habitspen.feature.today.navigation.TodayLinks
import com.habitspen.feature.today.navigation.TodayMessage
import com.habitspen.feature.today.navigation.TodayOverlay
import com.habitspen.feature.today.navigation.TodayTab
import kotlin.math.roundToInt

private const val REVEAL_START_SCALE = 0.985f

// Welcome giving way to Home (`_RootSwitchTransition` in Flutter's main.dart).
private const val HOME_IN_MS = 420
private const val HOME_FADE_DELAY_MS = 42
private const val WELCOME_OUT_MS = 260
private const val HOME_FROM_SCALE = 0.975f
private const val HOME_RISE = 0.035f
private const val WELCOME_TO_SCALE = 0.96f

/** Adds the features' entries to the back stack. */
internal fun interface FeatureEntries {
    fun addTo(scope: EntryProviderScope<NavKey>, onDone: (EditorOutcome) -> Unit, onHistory: () -> Unit)
}

/**
 * What the features offer the app. It is made outside composition, where the store may be handed on
 * (HP10): [welcome], [today] and [tiles] make the state holders of those screens, and [entries] adds
 * the editors.
 */
internal class Features(
    val welcome: ViewModelProvider.Factory,
    val today: ViewModelProvider.Factory,
    val tiles: ViewModelProvider.Factory,
    val entries: FeatureEntries,
)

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
    val today = (kind as? AppToastKind.Today)?.message as? TodayMessage.Cleared
    return today?.undo ?: ((kind as? AppToastKind.Tiles)?.message as? TilesMessage.Cleared)?.undo
}

/** Home rises over Welcome as it fades; every other change of the screen is at once. */
private fun modeChange(from: AppScreenMode, to: AppScreenMode, motion: HpMotion): ContentTransform {
    if (from != AppScreenMode.Welcome || to != AppScreenMode.Home || !motion.isFull) {
        return ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = null)
    }
    val fadeMs = HOME_IN_MS - HOME_FADE_DELAY_MS
    val enter = fadeIn(motion.motionTween(fadeMs, HpEasing.EaseOutCubic, delayMs = HOME_FADE_DELAY_MS)) +
        slideInVertically(motion.motionTween(HOME_IN_MS)) { (it * HOME_RISE).roundToInt() } +
        scaleIn(motion.motionTween(HOME_IN_MS), initialScale = HOME_FROM_SCALE)
    val exit = fadeOut(motion.motionTween(WELCOME_OUT_MS, LinearEasing)) +
        scaleOut(motion.motionTween(WELCOME_OUT_MS, HpEasing.EaseInOutCubic), targetScale = WELCOME_TO_SCALE)
    return ContentTransform(enter, exit, targetContentZIndex = 1f, sizeTransform = null)
}

@Composable
private fun AppModeBody(
    state: AppUiState,
    onEvent: (AppEvent) -> Unit,
    features: Features,
    revealProvider: () -> Float,
) {
    val motion = HpTheme.motion
    AnimatedContent(
        targetState = state.screenMode,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val s = REVEAL_START_SCALE + (1f - REVEAL_START_SCALE) * revealProvider()
                scaleX = s
                scaleY = s
            },
        transitionSpec = { modeChange(from = initialState, to = targetState, motion = motion) },
        contentKey = { it::class },
        label = "AppScreenMode",
    ) { mode ->
        when (mode) {
            AppScreenMode.Opening -> Unit

            is AppScreenMode.CannotOpen -> CannotOpenScreen(
                problem = mode.problem,
                onTryAgain = { onEvent(AppEvent.TryAgain) },
            )

            AppScreenMode.Welcome -> Welcome(
                factory = features.welcome,
                onLogIn = { onEvent(AppEvent.ShowNotYetToast) },
            )

            AppScreenMode.Home -> HomeNavHost(state = state, onEvent = onEvent, features = features)
        }
    }
}

@Composable
private fun HomeNavHost(state: AppUiState, onEvent: (AppEvent) -> Unit, features: Features) {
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
                HomeTabs(state = state, onEvent = onEvent, features = features, open = { key -> open(key) })
            }
            features.entries.addTo(this, onDone = done, onHistory = { onEvent(AppEvent.ShowNotYetToast) })
        },
    )
}

@Composable
private fun HomeTabs(state: AppUiState, onEvent: (AppEvent) -> Unit, features: Features, open: (NavKey) -> Unit) {
    var isEditingLayout by remember { mutableStateOf(false) }
    var returns by remember { mutableIntStateOf(0) }
    val todayLinks = todayLinks(open = open, onEvent = onEvent, onEditing = { isEditingLayout = it })
    HomeShell(
        // Dragging Tiles about mustn't turn the page.
        swipeEnabled = !isEditingLayout,
        onReselectToday = { returns++ },
        overlay = {
            TilesOverlay(factory = features.tiles)
            TodayOverlay(factory = features.today, links = todayLinks, navigationInset = navigationInset())
        },
    ) { tab, isShown ->
        HomeTabContent(
            tab = tab,
            state = state,
            onEvent = onEvent,
            today = {
                TodayTab(
                    factory = features.today,
                    links = todayLinks,
                    returns = returns,
                    navigationInset = navigationInset(),
                )
            },
            tiles = {
                TilesTab(
                    factory = features.tiles,
                    links = tilesLinks(open = open, onEvent = onEvent),
                    isShown = isShown,
                    bottomInset = hpBottomBarClearance(),
                )
            },
        )
    }
}

/** The height of the system's own bar below the app. */
@Composable
private fun navigationInset(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

@Composable
private fun HomeTabContent(
    tab: HomeTab,
    state: AppUiState,
    onEvent: (AppEvent) -> Unit,
    today: @Composable () -> Unit,
    tiles: @Composable () -> Unit,
) {
    when (tab) {
        HomeTab.TODAY -> today()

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

/** Where Today leads. The Habit page and the Journal come in Stage C. */
private fun todayLinks(open: (NavKey) -> Unit, onEvent: (AppEvent) -> Unit, onEditing: (Boolean) -> Unit): TodayLinks =
    TodayLinks(
        onNewHabit = { open(HabitEditorKey()) },
        onNewRoutine = { open(RoutineEditorKey()) },
        onEditRoutine = { open(RoutineEditorKey(it)) },
        onOpenHabit = { onEvent(AppEvent.ShowNotYetToast) },
        onWrite = { onEvent(AppEvent.ShowNotYetToast) },
        onMessage = { onEvent(AppEvent.TodaySaid(it)) },
        onEditing = onEditing,
    )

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
    is AppToastKind.Today -> todayToastText(kind.message)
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
