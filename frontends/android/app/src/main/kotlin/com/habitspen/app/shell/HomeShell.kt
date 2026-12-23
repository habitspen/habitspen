package com.habitspen.app.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Tab tap slide duration in milliseconds (`home_shell.dart`, stage-b.md §7). */
public const val SHELL_TAP_SLIDE_MS: Int = 240

/** Distance fraction required to advance a tab on slow drag (30%). */
public const val SHELL_SWIPE_TURN_SHARE: Float = 0.30f

/** Fling velocity threshold in dp/s (300 dp/s). */
public const val SHELL_SWIPE_FLING_DP: Float = 300f

/** Outer edge rubber-band cap (8% of viewport width). */
public const val SHELL_EDGE_GIVE: Float = 0.08f

/**
 * Five-tab Home shell (`home_shell.dart`, stage-b.md §7, S1, S5):
 * - Hosts all 5 tabs in a [SaveableStateHolder] with lazy first-visit composition (S5): hidden
 *   tabs draw nothing, run no animations, and receive `isActive = false` so they don't collect.
 * - Finger-following 1:1 horizontal swipe across multiple tabs with a light tick at each boundary,
 *   30% / 300 dp/s settle, 8% outer edge give, and release-only switch under `MotionLevel.FADES`.
 * - Tap slides side by side in 240 ms with a light tick; tapping Today while open invokes
 *   [onReselectToday].
 * - System Back first closes any open tab state ([onTabBack]), then switches to Today, then exits.
 */
@Composable
public fun HomeShell(
    modifier: Modifier = Modifier,
    initialTab: HomeTab = HomeTab.TODAY,
    swipeEnabled: Boolean = true,
    onReselectToday: () -> Unit = {},
    onTabBack: (HomeTab) -> Boolean = { false },
    tabContent: @Composable (tab: HomeTab, isActive: Boolean) -> Unit,
) {
    val stateHolder = rememberSaveableStateHolder()
    var selectedOrdinal by rememberSaveable { mutableIntStateOf(initialTab.ordinal) }
    val selectedTab = HomeTab.entries[selectedOrdinal]
    val controller = rememberShellController(
        initialOrdinal = selectedOrdinal,
        swipeEnabled = swipeEnabled,
        onCommitOrdinal = { selectedOrdinal = it },
    )

    BackHandler(enabled = selectedTab != HomeTab.TODAY || onTabBack(selectedTab)) {
        if (!onTabBack(selectedTab) && selectedTab != HomeTab.TODAY) {
            controller.tapTab(HomeTab.TODAY)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { controller.widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .shellSwipe(controller),
    ) {
        ShellTabViewport(
            stateHolder = stateHolder,
            selectedTab = selectedTab,
            controller = controller,
            tabContent = tabContent,
        )
        HpBottomBar(
            selectedTab = selectedTab,
            positionProvider = { controller.visualPosition() },
            onSelectTab = { tapped ->
                if (tapped == HomeTab.TODAY && selectedTab == HomeTab.TODAY) {
                    onReselectToday()
                } else {
                    controller.tapTab(tapped)
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun ShellTabViewport(
    stateHolder: SaveableStateHolder,
    selectedTab: HomeTab,
    controller: ShellController,
    tabContent: @Composable (tab: HomeTab, isActive: Boolean) -> Unit,
) {
    var visited by remember { mutableStateOf(setOf(selectedTab)) }
    LaunchedEffect(selectedTab) {
        if (selectedTab !in visited) visited = visited + selectedTab
    }
    val visibleTabs = controller.visibleTabs(selectedTab = selectedTab)
    LaunchedEffect(visibleTabs) {
        if (!visited.containsAll(visibleTabs)) visited = visited + visibleTabs
    }

    Box(modifier = Modifier.fillMaxSize()) {
        for (tab in visibleTabs) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = (tab.ordinal - controller.visualPosition()) * size.width
                    },
            ) {
                stateHolder.SaveableStateProvider(key = tab.name) {
                    tabContent(tab, tab == selectedTab && !controller.isAnimatingOrDragging())
                }
            }
        }
    }
}

internal data class ShellSwipeMetrics(val touchSlop: Float, val flingThresholdPx: Float)

@Stable
internal class ShellController(
    initialOrdinal: Int,
    val scope: CoroutineScope,
    val metrics: ShellSwipeMetrics,
    val latestMotion: State<HpMotion>,
    val latestHaptics: State<HpHaptics>,
    val latestSwipeEnabled: State<Boolean>,
    val latestOnCommit: State<(Int) -> Unit>,
) {
    val pagePos: Animatable<Float, *> = Animatable(initialOrdinal.toFloat())
    var widthPx: Float by mutableFloatStateOf(1f)
    var isDragging: Boolean by mutableStateOf(false)
        private set
    var committedOrdinal: Int = initialOrdinal
        private set
    private var lastTickIndex: Int = initialOrdinal

    fun visualPosition(): Float = pagePos.value

    fun isAnimatingOrDragging(): Boolean = isDragging || pagePos.isRunning

    fun visibleTabs(selectedTab: HomeTab): List<HomeTab> {
        val pos = pagePos.value
        val maxIdx = HomeTab.entries.lastIndex
        val low = floor(pos).toInt().coerceIn(minimumValue = 0, maximumValue = maxIdx)
        val high = ceil(pos).toInt().coerceIn(minimumValue = 0, maximumValue = maxIdx)
        if (!isAnimatingOrDragging() && abs(pos - selectedTab.ordinal) < SETTLED_EPSILON) {
            return listOf(selectedTab)
        }
        return if (low == high) {
            listOf(HomeTab.entries[low])
        } else {
            listOf(HomeTab.entries[low], HomeTab.entries[high])
        }
    }

    fun tapTab(target: HomeTab) {
        val targetIdx = target.ordinal
        if (targetIdx == committedOrdinal && !pagePos.isRunning) return
        latestHaptics.value.tick(HapticTick.LIGHT)
        committedOrdinal = targetIdx
        lastTickIndex = targetIdx
        latestOnCommit.value(targetIdx)
        scope.launch {
            val motion = latestMotion.value
            if (motion.isFull) {
                pagePos.animateTo(
                    targetValue = targetIdx.toFloat(),
                    animationSpec = motion.slide(durationMs = SHELL_TAP_SLIDE_MS),
                )
            } else {
                pagePos.snapTo(targetIdx.toFloat())
            }
        }
    }

    fun startDrag() {
        isDragging = true
        lastTickIndex = pagePos.value.roundToInt().coerceIn(minimumValue = 0, maximumValue = HomeTab.entries.lastIndex)
    }

    fun updateDrag(rawTargetPos: Float) {
        val maxIdx = HomeTab.entries.lastIndex.toFloat()
        val bounded = applyShellEdgeGive(rawPos = rawTargetPos, maxIdx = maxIdx)
        val crossed = bounded.roundToInt().coerceIn(minimumValue = 0, maximumValue = HomeTab.entries.lastIndex)
        if (crossed != lastTickIndex) {
            lastTickIndex = crossed
            latestHaptics.value.tick(HapticTick.LIGHT)
        }
        if (latestMotion.value.isFull) {
            scope.launch { pagePos.snapTo(bounded) }
        }
    }

    fun endDrag(rawTargetPos: Float, velocityPx: Float) {
        isDragging = false
        val maxIdx = HomeTab.entries.lastIndex
        val startIdx = committedOrdinal
        val targetIdx = resolveTargetTab(
            startIdx = startIdx,
            rawTargetPos = rawTargetPos,
            velocityPx = velocityPx,
            flingThresholdPx = metrics.flingThresholdPx,
            maxIdx = maxIdx,
        )
        if (targetIdx != lastTickIndex && targetIdx != startIdx) {
            latestHaptics.value.tick(HapticTick.LIGHT)
        }
        committedOrdinal = targetIdx
        lastTickIndex = targetIdx
        latestOnCommit.value(targetIdx)
        scope.launch {
            val motion = latestMotion.value
            if (motion.isFull) {
                pagePos.animateTo(
                    targetValue = targetIdx.toFloat(),
                    animationSpec = motion.slide(durationMs = SHELL_TAP_SLIDE_MS),
                )
            } else {
                pagePos.snapTo(targetIdx.toFloat())
            }
        }
    }
}

@Composable
private fun rememberShellController(
    initialOrdinal: Int,
    swipeEnabled: Boolean,
    onCommitOrdinal: (Int) -> Unit,
): ShellController {
    val scope = rememberCoroutineScope()
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val density = LocalDensity.current
    val flingPx = with(density) { SHELL_SWIPE_FLING_DP.dp.toPx() }
    val latestMotion = rememberUpdatedState(HpTheme.motion)
    val latestHaptics = rememberUpdatedState(HpTheme.haptics)
    val latestSwipe = rememberUpdatedState(swipeEnabled)
    val latestCommit = rememberUpdatedState(onCommitOrdinal)
    val metrics = ShellSwipeMetrics(touchSlop = touchSlop, flingThresholdPx = flingPx)
    return remember(key1 = scope, key2 = metrics) {
        ShellController(
            initialOrdinal = initialOrdinal,
            scope = scope,
            metrics = metrics,
            latestMotion = latestMotion,
            latestHaptics = latestHaptics,
            latestSwipeEnabled = latestSwipe,
            latestOnCommit = latestCommit,
        )
    }
}

private fun Modifier.shellSwipe(controller: ShellController): Modifier = pointerInput(controller) {
    handleShellGestures(controller)
}

private const val SETTLED_EPSILON = 0.001f

private enum class DragPhase { PENDING, HORIZONTAL, YIELDED }

private class ShellDragSession(
    val startPos: Float,
    val touchSlop: Float,
    val widthPx: Float,
    val tracker: VelocityTracker,
) {
    var phase: DragPhase = DragPhase.PENDING
    var totalDx: Float = 0f
    var totalDy: Float = 0f
    var lastRawPos: Float = startPos

    fun step(dx: Float, dy: Float, swipeEnabled: Boolean, onStart: () -> Unit): Boolean {
        if (!swipeEnabled || phase == DragPhase.YIELDED) {
            phase = DragPhase.YIELDED
            return false
        }
        totalDx += dx
        totalDy += dy
        if (phase == DragPhase.PENDING) {
            phase = resolveDragPhase(totalDx = totalDx, totalDy = totalDy, touchSlop = touchSlop)
            if (phase == DragPhase.HORIZONTAL) onStart()
        }
        if (phase != DragPhase.HORIZONTAL) return false
        lastRawPos = startPos - totalDx / widthPx
        return true
    }
}

private fun resolveDragPhase(totalDx: Float, totalDy: Float, touchSlop: Float): DragPhase = when {
    abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx) -> DragPhase.YIELDED
    abs(totalDx) >= touchSlop -> DragPhase.HORIZONTAL
    else -> DragPhase.PENDING
}

private suspend fun PointerInputScope.handleShellGestures(controller: ShellController) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
        val session = ShellDragSession(
            startPos = controller.visualPosition(),
            touchSlop = controller.metrics.touchSlop,
            widthPx = controller.widthPx,
            tracker = tracker,
        )

        horizontalDrag(down.id) { change ->
            val delta = change.positionChange()
            session.tracker.addPosition(change.uptimeMillis, change.position)
            val active = session.step(
                dx = delta.x,
                dy = delta.y,
                swipeEnabled = controller.latestSwipeEnabled.value,
                onStart = controller::startDrag,
            )
            if (active) {
                change.consume()
                controller.updateDrag(session.lastRawPos)
            }
        }

        if (session.phase == DragPhase.HORIZONTAL) {
            controller.endDrag(rawTargetPos = session.lastRawPos, velocityPx = session.tracker.calculateVelocity().x)
        }
    }
}

private fun applyShellEdgeGive(rawPos: Float, maxIdx: Float): Float = when {
    rawPos < 0f -> {
        val over = -rawPos
        -SHELL_EDGE_GIVE * (over / (over + SHELL_EDGE_GIVE))
    }

    rawPos > maxIdx -> {
        val over = rawPos - maxIdx
        maxIdx + SHELL_EDGE_GIVE * (over / (over + SHELL_EDGE_GIVE))
    }

    else -> rawPos
}

private fun resolveTargetTab(
    startIdx: Int,
    rawTargetPos: Float,
    velocityPx: Float,
    flingThresholdPx: Float,
    maxIdx: Int,
): Int {
    val delta = rawTargetPos - startIdx
    val base = when {
        abs(delta) >= 1f -> rawTargetPos.roundToInt()
        velocityPx < -flingThresholdPx -> startIdx + 1
        velocityPx > flingThresholdPx -> startIdx - 1
        delta >= SHELL_SWIPE_TURN_SHARE -> startIdx + 1
        delta <= -SHELL_SWIPE_TURN_SHARE -> startIdx - 1
        else -> startIdx
    }
    return base.coerceIn(minimumValue = 0, maximumValue = maxIdx)
}
