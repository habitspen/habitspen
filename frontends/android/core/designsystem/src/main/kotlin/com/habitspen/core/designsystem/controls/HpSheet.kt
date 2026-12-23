package com.habitspen.core.designsystem.controls

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpTopHighlight
import kotlinx.coroutines.launch

private const val SHEET_IN_MS = 340
private const val SHEET_OUT_MS = 260
private const val SHEET_REBOUND_MS = 240
private const val DISMISS_SHARE = 0.28f
private const val DISMISS_FLING_DP_PER_SEC = 500f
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
    val flingPx = with(density) { DISMISS_FLING_DP_PER_SEC.dp.toPx() }
    val reboundSpec = motion.slide<Float>(durationMs = SHEET_REBOUND_MS)
    val rebound: () -> Unit = {
        scope.launch { dragOffsetPx.animateTo(targetValue = 0f, animationSpec = reboundSpec) }
    }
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
            val farEnough = rawDragPx > sheetHeightPx * DISMISS_SHARE || velocity > flingPx
            rawDragPx = 0f
            handleSheetRelease(canClose, farEnough, onDismiss, rebound, onCloseBlocked)
        },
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
    LaunchedEffect(visible) {
        if (visible) {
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
            modifier = Modifier.align(Alignment.BottomCenter),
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
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(topStart = HpRadii.R28, topEnd = HpRadii.R28)
    val dragState = rememberDraggableState(onDelta = onDragDelta)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { onHeightMeasured(it.height) }
            .graphicsLayer {
                val h = size.height.coerceAtLeast(1f)
                val hiddenShift = (1f - enterProvider()) * h
                translationY = (hiddenShift + dragProvider()).coerceAtLeast(0f)
            }
            .background(color = colors.sheetBackground, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .hpTopHighlight(color = colors.hairTopHighlight, cornerRadius = HpRadii.R28)
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStopped = { velocity -> onDragStopped(velocity) },
            )
            .pointerInput(Unit) { detectTapGestures {} }
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = HpSpace.L, vertical = HpSpace.S),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 4.dp, bottom = HpSpace.M)
                .size(width = 36.dp, height = 4.dp)
                .background(color = colors.lineStrong, shape = RoundedCornerShape(HpRadii.FULL)),
        )
        content()
    }
}

/**
 * Standard editor sheet header with Cancel, centered title, and Save pill (`HpEditorHeader`).
 */
@Composable
public fun HpEditorHeader(
    title: String,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    saveEnabled: Boolean = true,
) {
    val colors = HpTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = HpSpace.M),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        HpPillButton(
            label = stringResource(R.string.ds_cancel),
            onClick = onCancel,
            primary = false,
        )
        BasicText(
            text = title,
            style = HpType.heading(sizeSp = 18f).copy(color = colors.ink),
        )
        HpPillButton(
            label = stringResource(R.string.ds_save),
            onClick = onSave,
            primary = true,
            enabled = saveEnabled,
        )
    }
}
