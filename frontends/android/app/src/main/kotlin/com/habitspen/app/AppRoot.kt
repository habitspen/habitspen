package com.habitspen.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.habitspen.app.cannotopen.CannotOpenScreen
import com.habitspen.app.launch.HpLaunchIntro
import com.habitspen.app.theme.ThemeCrossDissolve
import com.habitspen.core.designsystem.controls.HpToastDuration
import com.habitspen.core.designsystem.controls.HpToastHost
import com.habitspen.core.designsystem.controls.HpToastState
import com.habitspen.core.designsystem.controls.LocalHpCovered
import com.habitspen.core.designsystem.controls.rememberHpToastState
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.rememberHpHaptics
import com.habitspen.core.designsystem.motion.rememberHpMotion
import com.habitspen.core.designsystem.theme.HpBackdrop
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.security.LockState
import com.habitspen.core.ui.download.LocalSyncNews
import com.habitspen.core.ui.refusalText
import com.habitspen.core.ui.saveFailedText
import com.habitspen.feature.auth.navigation.LockScreen
import com.habitspen.feature.auth.navigation.WelcomeBack
import com.habitspen.feature.tiles.navigation.EditorOutcome
import com.habitspen.feature.tiles.navigation.TilesMessage
import com.habitspen.feature.today.navigation.TodayMessage
import kotlin.math.roundToInt

private const val REVEAL_START_SCALE = 0.985f

// Welcome giving way to Home (`_RootSwitchTransition` in Flutter's main.dart).
private const val HOME_IN_MS = 420
private const val HOME_FADE_DELAY_MS = 42
private const val WELCOME_OUT_MS = 260
private const val HOME_FROM_SCALE = 0.975f
private const val HOME_RISE = 0.035f
private const val WELCOME_TO_SCALE = 0.96f

// The lock page leaving (stage-d.md §4.4).
private const val UNLOCK_MS = 280
private const val UNLOCK_TO_SCALE = 1.03f

/**
 * Root composable hosted by [MainActivity]: applies [HpTheme], [ThemeCrossDissolve], Navigation 3
 * [NavDisplay] with [SheetSceneStrategy], cold-start [HpLaunchIntro], root [HpToastHost] and the
 * lock page. From below: pages and sheets, toasts, the lock, the start animation (stage-d.md §4.5).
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
    // False while a page covers Home, so that a toast sits where there is no bar.
    var barShown by remember { mutableStateOf(true) }

    HpTheme(
        theme = state.theme,
        accent = state.accent,
        motion = motion,
        haptics = haptics,
        celebrations = state.celebrations,
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            CoveredByLock(isLocked = state.lock.isLocked) {
                GreetedBody(state = state, onEvent = onEvent, features = features) {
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
                                    onBarShown = { barShown = it },
                                )
                            }
                        }
                    }

                    HpToastHost(
                        state = toastState,
                        hasBottomBar = state.screenMode is AppScreenMode.Home && barShown,
                    )
                }
            }

            LockLayer(lock = state.lock, onUnlock = { onEvent(AppEvent.Unlock) })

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
        }
    }
}

/**
 * [body] with the greeting after a log-in over it, while there is one. Only the greeting is read out
 * then.
 */
@Composable
private fun GreetedBody(
    state: AppUiState,
    onEvent: (AppEvent) -> Unit,
    features: Features,
    body: @Composable () -> Unit,
) {
    val greeted = if (state.welcomeBack != null) Modifier.clearAndSetSemantics {} else Modifier
    Box(modifier = Modifier.fillMaxSize().then(greeted)) { body() }
    state.welcomeBack?.let { isMoving ->
        WelcomeBack(
            factory = features.account.welcomeBack,
            isMoving = isMoving,
            onDone = { onEvent(AppEvent.WelcomeBackDone) },
        )
    }
}

/**
 * Everything the lock covers. While it is locked nothing in here is placed, so it is not drawn,
 * touched, reached by a keyboard or photographed, and nothing of it is read out; it keeps all it
 * holds. Back does nothing, and the questions that are windows of their own are not drawn either.
 */
@Composable
private fun CoveredByLock(isLocked: Boolean, content: @Composable () -> Unit) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(isLocked) {
        if (isLocked) {
            focus.clearFocus(force = true)
            keyboard?.hide()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (isLocked) Modifier.clearAndSetSemantics {} else Modifier)
            .layout { measurable, constraints ->
                val below = measurable.measure(constraints)
                layout(width = below.width, height = below.height) { if (!isLocked) below.place(x = 0, y = 0) }
            },
    ) {
        CompositionLocalProvider(LocalHpCovered provides isLocked, content = content)
    }
    SwallowBack(isOn = isLocked)
}

/**
 * Takes Back and does nothing with it. It outranks every other handler, also one of a page that is
 * composed later, such as a tab prepared after the start.
 */
@Composable
private fun SwallowBack(isOn: Boolean) {
    val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher ?: return
    DisposableEffect(dispatcher, isOn) {
        val handler = object : NavigationEventHandler<NavigationEventInfo>(NavigationEventInfo.None, isOn) {
            override fun onBackCompleted() = Unit
        }
        dispatcher.addHandler(handler, NavigationEventDispatcher.PRIORITY_OVERLAY)
        onDispose { handler.remove() }
    }
}

/** The lock page. It is there at once, so that no half-faded page is photographed, and fades away. */
@Composable
private fun LockLayer(lock: LockState, onUnlock: () -> Unit) {
    val motion = HpTheme.motion
    val fade = fadeOut(motion.fade(UNLOCK_MS))
    val exit = if (motion.isFull) {
        fade + scaleOut(motion.motionTween(UNLOCK_MS), targetScale = UNLOCK_TO_SCALE)
    } else {
        fade
    }
    AnimatedVisibility(visible = lock.isLocked, enter = EnterTransition.None, exit = exit) {
        LockScreen(
            problem = lock.problem,
            isAsking = lock.isAsking,
            onUnlock = onUnlock,
            modifier = Modifier.fillMaxSize(),
        )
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
            duration = durationOf(asked.kind, hasAction = action != null),
            onAction = action,
        )
        onEvent(AppEvent.ConsumeToast(asked.id))
    }
}

/** What **Undo** on this toast does, or null where it offers none. */
private fun undoFor(kind: AppToastKind, onEvent: (AppEvent) -> Unit): (() -> Unit)? {
    if (kind is AppToastKind.Words) return kind.words.undo
    val archived = ((kind as? AppToastKind.Editor)?.outcome as? EditorOutcome.HabitArchived)?.habit
    if (archived != null) return { onEvent(AppEvent.UndoArchive(archived)) }
    val today = (kind as? AppToastKind.Today)?.message as? TodayMessage.Cleared
    return today?.undo ?: ((kind as? AppToastKind.Tiles)?.message as? TilesMessage.Cleared)?.undo
}

/** How long a toast stays. The screens of Stage C say which of theirs stay long. */
private fun durationOf(kind: AppToastKind, hasAction: Boolean): HpToastDuration {
    val isLong = if (kind is AppToastKind.Words) kind.words.isLong else hasAction
    return if (isLong) HpToastDuration.WITH_ACTION else HpToastDuration.DEFAULT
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
    onBarShown: (Boolean) -> Unit,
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

            AppScreenMode.Welcome -> SignedOutNavHost(
                welcomeSeen = state.welcomeSeen,
                onEvent = onEvent,
                features = features,
            )

            AppScreenMode.Home -> CompositionLocalProvider(LocalSyncNews provides state.syncNews) {
                HomeNavHost(
                    onEvent = onEvent,
                    features = features,
                    onBarShown = onBarShown,
                    // A tapped notification waits until the app is open.
                    link = state.link.takeIf { !state.lock.isLocked },
                    linkHabit = state.linkHabit,
                    logIns = state.logIns,
                )
            }
        }
    }
}

@Composable
private fun toastText(kind: AppToastKind): String = when (kind) {
    is AppToastKind.Today -> todayToastText(kind.message)
    is AppToastKind.Tiles -> tilesToastText(kind.message)
    is AppToastKind.Editor -> editorToastText(kind.outcome)
    is AppToastKind.Refused -> refusalText(kind.problem)
    is AppToastKind.Failed -> saveFailedText(kind.storageFull)
    is AppToastKind.Words -> kind.words.text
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
