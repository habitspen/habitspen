package com.habitspen.core.designsystem.controls

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.hpTopHighlight
import kotlinx.coroutines.launch

private val HANDLE_GAP = 10.dp
private val HANDLE_HEIGHT = 5.dp
private val SHEET_MAX_WIDTH = 640.dp
private const val SHEET_IN_MS = 340
private const val SHEET_OUT_MS = 260
private const val SHEET_REBOUND_MS = 240

/** How far down a sheet closes, as today's app: an editor after a short pull, any other past half its height. */
private val EDITOR_DISMISS_PULL = 120.dp

private const val DISMISS_SHARE = 0.5f
private val DISMISS_FLING_PER_SECOND = 700.dp
private const val BLOCKED_MAX_PULL_DP = 56f
private const val BLOCKED_DAMPING = 0.25f

/** `Curves.easeOutCubic` run backwards, as Flutter's `reverseCurve` plays it. */
private val SheetOutEasing = Easing { fraction -> 1f - HpEasing.EaseOutCubic.transform(1f - fraction) }

/**
 * Habits Pen bottom sheet (`showHpBottomSheet`, stage-b.md §5.1):
 * - Top corner radius 28 dp with grab bar, 340 ms in and 260 ms out over `colors.scrim`.
 * - Swiping down follows the finger when [canClose] is true; when [canClose] is false it follows
 *   with light resistance, rebounds in 240 ms, and invokes [onCloseBlocked].
 * - System Back, predictive back, and tapping the scrim follow the exact same guard (E-06).
 * - It always slides in, also when it is [visible] from its first frame; [onClosed] runs once it has
 *   slid out after [visible] turned false.
 * - `imePadding()` pushes only the sheet's content above the keyboard, never the screen behind.
 * - Opening takes the cursor from the screen behind, so its keyboard never stays over the sheet. A
 *   field in the sheet can still ask for it.
 * - A sheet with its own header at the very top turns [showHandle] off.
 * - [isEditor] is a sheet something is written or set up in: it closes after a pull of 120 dp, any
 *   other after half its height, and either after a flick.
 */
// Reason: the sheet's guard, its two callbacks and its content are one public contract.
@Suppress("LongParameterList")
@Composable
public fun HpSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    canClose: Boolean = true,
    onCloseBlocked: () -> Unit = {},
    onClosed: () -> Unit = {},
    showHandle: Boolean = true,
    isEditor: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = HpTheme.motion
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var mounted by remember { mutableStateOf(visible) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    val enterFraction = remember { Animatable(0f) }
    val dragOffsetPx = remember { Animatable(0f) }
    var rawDragPx by remember { mutableFloatStateOf(0f) }

    SheetVisibilityEffect(
        visible = visible,
        mounted = mounted,
        enterFraction = enterFraction,
        dragOffsetPx = dragOffsetPx,
        onMountedChange = { mounted = it },
        onClosed = onClosed,
    )
    if (!mounted) return

    val maxBlockedPx = with(density) { BLOCKED_MAX_PULL_DP.dp.toPx() }
    val flingPx = with(density) { DISMISS_FLING_PER_SECOND.toPx() }
    val reboundSpec = motion.slide<Float>(durationMs = SHEET_REBOUND_MS)
    val rebound: () -> Unit = { scope.launch { dragOffsetPx.animateTo(targetValue = 0f, animationSpec = reboundSpec) } }
    val attemptClose: () -> Unit = {
        if (canClose) {
            onDismiss()
        } else {
            rebound()
            onCloseBlocked()
        }
    }
    SheetPredictiveBack(
        visible = visible,
        canClose = canClose,
        sheetHeightPx = sheetHeightPx,
        maxBlockedPx = maxBlockedPx,
        dragOffsetPx = dragOffsetPx,
        onAttemptClose = attemptClose,
        onCancelRebound = rebound,
    )
    SheetOverlayBox(
        modifier = modifier,
        enterProvider = { enterFraction.value },
        dragProvider = { dragOffsetPx.value },
        onScrimClick = attemptClose,
        onHeightMeasured = { sheetHeightPx = it },
        onDragDelta = { delta ->
            rawDragPx = (rawDragPx + delta).coerceAtLeast(0f)
            val target = computeSheetDragTarget(rawDragPx = rawDragPx, canClose = canClose, maxBlockedPx = maxBlockedPx)
            scope.launch { dragOffsetPx.snapTo(target) }
        },
        onDragStopped = { velocity ->
            val pullPx = if (isEditor) with(density) { EDITOR_DISMISS_PULL.toPx() } else sheetHeightPx * DISMISS_SHARE
            val farEnough = rawDragPx > pullPx || velocity > flingPx
            rawDragPx = 0f
            handleSheetRelease(canClose, farEnough, onDismiss, rebound, onCloseBlocked)
        },
        showHandle = showHandle,
        content = content,
    )
}

@Composable
private fun SheetVisibilityEffect(
    visible: Boolean,
    mounted: Boolean,
    enterFraction: Animatable<Float, *>,
    dragOffsetPx: Animatable<Float, *>,
    onMountedChange: (Boolean) -> Unit,
    onClosed: () -> Unit,
) {
    val motion = HpTheme.motion
    val latestOnClosed by rememberUpdatedState(onClosed)
    val focus = LocalFocusManager.current
    // Composed before the sheet's content, so this runs before a field in the sheet asks for the cursor.
    LaunchedEffect(visible) {
        if (visible) {
            focus.clearFocus()
            onMountedChange(true)
            dragOffsetPx.snapTo(0f)
            enterFraction.animateTo(
                targetValue = 1f,
                animationSpec = motion.motionTween(durationMs = SHEET_IN_MS, easing = HpEasing.EaseOutCubic),
            )
        } else if (mounted) {
            enterFraction.animateTo(
                targetValue = 0f,
                animationSpec = motion.motionTween(durationMs = SHEET_OUT_MS, easing = SheetOutEasing),
            )
            onMountedChange(false)
            latestOnClosed()
        }
    }
}

private fun computeSheetDragTarget(rawDragPx: Float, canClose: Boolean, maxBlockedPx: Float): Float =
    if (canClose) rawDragPx else (rawDragPx * BLOCKED_DAMPING).coerceAtMost(maxBlockedPx)

private fun handleSheetRelease(
    canClose: Boolean,
    farEnough: Boolean,
    onDismiss: () -> Unit,
    onRebound: () -> Unit,
    onCloseBlocked: () -> Unit,
) {
    if (canClose && farEnough) {
        onDismiss()
    } else {
        onRebound()
        if (!canClose && farEnough) onCloseBlocked()
    }
}

// Reason: private sheet sub-composable forwards state lambdas without allocating a holder object.
@Suppress("LongParameterList")
@Composable
private fun SheetPredictiveBack(
    visible: Boolean,
    canClose: Boolean,
    sheetHeightPx: Int,
    maxBlockedPx: Float,
    dragOffsetPx: Animatable<Float, *>,
    onAttemptClose: () -> Unit,
    onCancelRebound: () -> Unit,
) {
    PredictiveBackHandler(enabled = visible) { backEvents ->
        var completed = false
        try {
            backEvents.collect { event ->
                val maxShift = if (canClose) sheetHeightPx.coerceAtLeast(1) * 0.45f else maxBlockedPx
                dragOffsetPx.snapTo(event.progress * maxShift)
            }
            completed = true
            onAttemptClose()
        } finally {
            if (!completed) onCancelRebound()
        }
    }
}

// Reason: private sheet overlay container forwards gesture callbacks and frame-read providers.
@Suppress("LongParameterList")
@Composable
private fun SheetOverlayBox(
    modifier: Modifier,
    enterProvider: () -> Float,
    dragProvider: () -> Float,
    onScrimClick: () -> Unit,
    onHeightMeasured: (Int) -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragStopped: (Float) -> Unit,
    showHandle: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = HpTheme.colors
    val scrimCd = stringResource(R.string.ds_close_sheet)
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = enterProvider() }
                .background(colors.scrim)
                .semantics { contentDescription = scrimCd }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onScrimClick,
                ),
        )
        SheetSurface(
            enterProvider = enterProvider,
            dragProvider = dragProvider,
            onHeightMeasured = onHeightMeasured,
            onDragDelta = onDragDelta,
            onDragStopped = onDragStopped,
            // Never under the status bar, however much there is to show. Turned sideways it keeps
            // clear of the buttons and the camera, and is no wider than today's app's.
            modifier = Modifier.align(Alignment.BottomCenter).statusBarsPadding().hpSideInsets()
                .widthIn(max = SHEET_MAX_WIDTH),
            showHandle = showHandle,
            content = content,
        )
    }
}

// Reason: private sheet surface forwards gesture callbacks and frame-read providers cleanly.
@Suppress("LongParameterList")
@Composable
private fun SheetSurface(
    enterProvider: () -> Float,
    dragProvider: () -> Float,
    onHeightMeasured: (Int) -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragStopped: (Float) -> Unit,
    showHandle: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(topStart = HpRadii.R28, topEnd = HpRadii.R28)
    val dragState = rememberDraggableState(onDelta = onDragDelta)
    val handlePx = with(LocalDensity.current) { if (showHandle) (HANDLE_GAP + HANDLE_HEIGHT).roundToPx() else 0 }
    val asks = remember(handlePx) { SheetAsks(handlePx) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .fittedSheetCap(asks)
            .onSizeChanged {
                asks.stands(it.height - handlePx)
                onHeightMeasured(it.height)
            }
            .graphicsLayer {
                val h = size.height.coerceAtLeast(1f)
                val hiddenShift = (1f - enterProvider()) * h
                translationY = (hiddenShift + dragProvider()).coerceAtLeast(0f)
            }
            .background(color = colors.sheetBackground, shape = shape)
            .sheetEdge(color = colors.hairBorder.takeIf { colors.isDark })
            .hpTopHighlight(color = colors.hairTopHighlight, cornerRadius = HpRadii.R28)
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStopped = { velocity -> onDragStopped(velocity) },
            )
            .pointerInput(Unit) { detectTapGestures {} }
            .then(if (asks.lists == 0) Modifier.navigationBarsPadding() else Modifier)
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showHandle) {
            Box(
                modifier = Modifier
                    .padding(top = HANDLE_GAP)
                    .size(width = 40.dp, height = HANDLE_HEIGHT)
                    .background(color = colors.lineStrong, shape = RoundedCornerShape(HpRadii.FULL)),
            )
        }
        CompositionLocalProvider(LocalSheetAsks provides asks, LocalSheetHeight provides asks.height) {
            content()
        }
    }
}

/** A sheet's line, as today's app has it on the dark themes: along the top and down both sides, never the foot. */
private fun Modifier.sheetEdge(color: Color?): Modifier {
    if (color == null) return this
    return drawWithContent {
        drawContent()
        val width = 1.dp.toPx()
        val half = width / 2f
        val radius = HpRadii.R28.toPx()
        val corner = radius * 2f - half
        val path = Path().apply {
            moveTo(x = half, y = size.height)
            val leftCorner = Rect(left = half, top = half, right = corner, bottom = corner)
            arcTo(leftCorner, startAngleDegrees = 180f, sweepAngleDegrees = 90f, forceMoveTo = false)
            val right = size.width - half
            val rightCorner = Rect(left = size.width - corner, top = half, right = right, bottom = corner)
            arcTo(rightCorner, startAngleDegrees = 270f, sweepAngleDegrees = 90f, forceMoveTo = false)
            lineTo(x = right, y = size.height)
        }
        drawPath(path = path, color = color, style = Stroke(width = width))
    }
}
