package com.habitspen.app.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import com.habitspen.core.designsystem.controls.LocalHpTabSwipe
import com.habitspen.core.designsystem.controls.detectHpSlide
import com.habitspen.core.designsystem.controls.hpSideInsets
import com.habitspen.core.designsystem.theme.HpBackdropFill
import com.habitspen.core.designsystem.theme.HpTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private const val QUIET_AFTER_START_MS = 1_500L
private const val QUIET_BETWEEN_TABS_MS = 250L

/**
 * Five-tab Home shell (`home_shell.dart`, stage-b.md §7, S1, S5):
 * - A tab is composed at its first visit, the others in quiet moments after the start, and then
 *   kept. A hidden tab is not placed, gets `isShown = false` and a stopped lifecycle, so it draws
 *   nothing and `collectAsStateWithLifecycle` pauses.
 * - Swipes follow the finger 1:1 over several tabs with a light tick at each; past 30% or faster
 *   than 300 dp/s goes on, a flick back stays. Under Reduce motion nothing moves until release.
 * - A tap slides the two tabs side by side in 240 ms, whatever lies between them; tapping Today
 *   while it is open invokes [onReselectToday].
 * - [overlay] is drawn over the tabs and the bar, for a tab's own sheets.
 * - Each new [request] shows its tab at once.
 * - A tab may have a part open that a swipe would disturb, such as Edit layout or Reorder: [openPart]
 *   returns what closes it. Meanwhile that tab, and no other, can't be swiped away, and system Back
 *   closes the part first; then Back goes to Today, then leaves the app.
 */
@Composable
public fun HomeShell(
    modifier: Modifier = Modifier,
    initialTab: HomeTab = HomeTab.TODAY,
    onReselectToday: () -> Unit = {},
    openPart: (HomeTab) -> (() -> Unit)? = { null },
    request: TabRequest? = null,
    overlay: @Composable () -> Unit = {},
    tabContent: @Composable (tab: HomeTab, isShown: Boolean) -> Unit,
) {
    val controller = rememberShellController(initialTab = initialTab, openPart = openPart)
    val selected = controller.selected
    val closePart = openPart(selected)

    BackHandler(enabled = closePart != null || selected != HomeTab.TODAY) {
        if (closePart != null) closePart() else controller.select(HomeTab.TODAY)
    }
    LaunchedEffect(controller) { controller.prepareOthersWhenQuiet() }
    // Kept, so that coming back from a page does not go to an asked-for tab a second time.
    var shownRequest by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(request?.number) {
        if (request == null || request.number <= shownRequest) return@LaunchedEffect
        shownRequest = request.number
        controller.jumpTo(request.tab)
    }

    Box(modifier = modifier.fillMaxSize()) {
        ShellPages(controller = controller, tabContent = tabContent)
        if (controller.isCovered) {
            HpBackdropFill(modifier = Modifier.graphicsLayer { alpha = controller.cover })
        }
        HpBottomBar(
            selectedTab = selected,
            positionProvider = controller::barPosition,
            onSelectTab = { tapped ->
                if (tapped == HomeTab.TODAY && controller.selected == HomeTab.TODAY) onReselectToday()
                controller.select(tapped)
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        overlay()
    }
}

@Composable
private fun ShellPages(controller: ShellController, tabContent: @Composable (tab: HomeTab, isShown: Boolean) -> Unit) {
    val stateHolder = rememberSaveableStateHolder()
    val composed = controller.composed
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { controller.widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(controller) {
                detectHpSlide(
                    mayStart = { controller.isSwipeEnabled },
                    onStart = controller::startDrag,
                    onDrag = controller::dragBy,
                    onEnd = controller::endDrag,
                )
            },
    ) {
        for (tab in HomeTab.entries) {
            if (tab !in composed) continue
            key(tab) {
                ShellPage(tab = tab, controller = controller) { isShown ->
                    stateHolder.SaveableStateProvider(key = tab.name) { tabContent(tab, isShown) }
                }
            }
        }
    }
}

@Composable
private fun ShellPage(tab: HomeTab, controller: ShellController, content: @Composable (isShown: Boolean) -> Unit) {
    val isShown by remember(controller, tab) { derivedStateOf { controller.isShown(tab) } }
    val lifecycleOwner = rememberLifecycleOwner(
        maxLifecycle = if (isShown) Lifecycle.State.RESUMED else Lifecycle.State.CREATED,
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .layout { measurable, constraints ->
                val page = measurable.measure(constraints)
                layout(width = page.width, height = page.height) {
                    if (controller.isShown(tab)) {
                        page.placeWithLayer(x = 0, y = 0) { translationX = controller.offsetOf(tab) * size.width }
                    }
                }
            }
            .hpSideInsets(),
    ) {
        CompositionLocalProvider(
            LocalLifecycleOwner provides lifecycleOwner,
            // A row that has run out of its own pages hands the rest of its drag to these.
            LocalHpTabSwipe provides controller.handOver,
        ) { content(isShown) }
    }
}

/** Composes the tabs nobody has visited yet, one at a time, never while something moves (S5). */
private suspend fun ShellController.prepareOthersWhenQuiet() {
    delay(QUIET_AFTER_START_MS)
    for (tab in HomeTab.entries) {
        if (tab in composed) continue
        snapshotFlow { isAtRest }.first { it }
        prepare(tab)
        delay(QUIET_BETWEEN_TABS_MS)
    }
}

@Composable
private fun rememberShellController(initialTab: HomeTab, openPart: (HomeTab) -> (() -> Unit)?): ShellController {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val flingPx = with(LocalDensity.current) { SHELL_SWIPE_FLING_DP.dp.toPx() }
    val motion = rememberUpdatedState(HpTheme.motion)
    val haptics = rememberUpdatedState(HpTheme.haptics)
    val openNow = rememberUpdatedState(openPart)
    val around = remember(focusManager, flingPx) {
        ShellSurroundings(
            motion = motion,
            haptics = haptics,
            maySwipe = { openNow.value(it) == null },
            flingThresholdPx = flingPx,
            clearFocus = { focusManager.clearFocus() },
        )
    }
    val saver = Saver<ShellController, Int>(
        save = { it.selected.ordinal },
        restore = { ShellController(initial = HomeTab.entries[it], scope = scope, around = around) },
    )
    return rememberSaveable(saver = saver) {
        ShellController(initial = initialTab, scope = scope, around = around)
    }
}
