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
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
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
import com.habitspen.app.shell.HpBottomBarTotalClearance
import com.habitspen.app.theme.ThemeCrossDissolve
import com.habitspen.app.trial.TrialEvent
import com.habitspen.app.trial.TrialScreen
import com.habitspen.app.trial.TrialViewModel
import com.habitspen.core.designsystem.controls.HpToastHost
import com.habitspen.core.designsystem.controls.rememberHpToastState
import com.habitspen.core.designsystem.motion.rememberHpHaptics
import com.habitspen.core.designsystem.motion.rememberHpMotion
import com.habitspen.core.designsystem.theme.HpBackdrop
import com.habitspen.core.designsystem.theme.HpTheme

private const val REVEAL_START_SCALE = 0.985f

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
    modifier: Modifier = Modifier,
) {
    val motion = rememberHpMotion(reduceMotion = state.reduceMotion)
    val haptics = rememberHpHaptics(enabled = state.haptics)
    val toastState = rememberHpToastState()
    val notYetMessage = stringResource(R.string.app_not_yet_body)

    LaunchedEffect(state.toast?.id) {
        val req = state.toast ?: return@LaunchedEffect
        val text = when (req.kind) {
            AppToastKind.NOT_YET -> notYetMessage
        }
        toastState.show(text = text)
        onEvent(AppEvent.ConsumeToast(req.id))
    }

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

@Composable
private fun AppModeBody(
    state: AppUiState,
    onEvent: (AppEvent) -> Unit,
    trialViewModel: TrialViewModel,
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
                )
            }
        }
    }
}

@Composable
private fun HomeNavHost(state: AppUiState, onEvent: (AppEvent) -> Unit, trialViewModel: TrialViewModel) {
    val backStack = rememberNavBackStack(configuration = appNavSavedStateConfig, HomeKey)
    val sheetStrategy = remember { SheetSceneStrategy<NavKey>() }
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
                ) { tab, _ ->
                    when (tab) {
                        HomeTab.TODAY -> TrialScreen(
                            viewModel = trialViewModel,
                            bottomInset = HpBottomBarTotalClearance,
                        )

                        HomeTab.TILES -> NotYetTabScreen(
                            title = stringResource(R.string.app_tab_tiles),
                            bottomInset = HpBottomBarTotalClearance,
                        )

                        HomeTab.JOURNAL -> NotYetTabScreen(
                            title = stringResource(R.string.app_tab_journal),
                            bottomInset = HpBottomBarTotalClearance,
                        )

                        HomeTab.STATS -> NotYetTabScreen(
                            title = stringResource(R.string.app_tab_stats),
                            bottomInset = HpBottomBarTotalClearance,
                        )

                        HomeTab.SETTINGS -> SettingsTestCardScreen(
                            state = state,
                            onEvent = onEvent,
                            bottomInset = HpBottomBarTotalClearance,
                        )
                    }
                }
            }
        },
    )
}
