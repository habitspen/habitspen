package com.habitspen.app.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconMotionState
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpTheme

private const val ICON_DP = 23
private const val PRESSED_SCALE = 0.9f
private const val PRESS_MS = 150
private const val TILT_DEGREES = -3f
private const val TILT_MIN_SCALE = 0.96f
private const val QUICK_TILT_MS = 420
private const val SLOW_TILT_MS = 560
private const val QUICK_ICON_MS = 620
private const val KNOB_SLIDE_UNITS = 7f
private const val TILES_MIN_SCALE = 0.48f
private const val STATS_MIN_SCALE = 0.55f
private val TILE_STARTS_MS = listOf(0, 70, 140, 140)
private val BAR_STARTS_MS = listOf(0, 80, 160)

/** `Curves.easeOut` in Flutter, for Today's tick. */
private val TickEasing = CubicBezierEasing(a = 0f, b = 0f, c = 0.58f, d = 1f)

/** The Journal ribbon's own curve in `_NavButtonState`. */
private val RibbonEasing = CubicBezierEasing(a = 0.2f, b = 0.8f, c = 0.2f, d = 1f)

/**
 * One tab's icon with its movement (`_NavButtonState` in `home_shell.dart`): it shrinks a little under
 * the finger, and when its tab is chosen it tilts upright while its parts draw themselves.
 */
@Composable
internal fun TabIcon(
    tab: HomeTab,
    isSelected: Boolean,
    tint: Color,
    interactionSource: InteractionSource,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val totalMs = tab.iconMotionMs
    val clock = rememberChosenClock(isSelected = isSelected, totalMs = totalMs)
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && motion.isFull) PRESSED_SCALE else 1f,
        animationSpec = motion.motionTween(durationMs = PRESS_MS),
        label = "tab press",
    )

    Box(
        modifier = modifier.graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
        },
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = tab.icon,
            modifier = Modifier.graphicsLayer {
                val tiltMs = if (totalMs > QUICK_ICON_MS) SLOW_TILT_MS else QUICK_TILT_MS
                val upright = window(nowMs = clock.value * totalMs, startMs = 0, endMs = tiltMs, HpEasing.EaseTilt)
                transformOrigin = TransformOrigin(pivotFractionX = 0.5f, pivotFractionY = 1f)
                rotationZ = TILT_DEGREES * (1f - upright)
                scaleX = TILT_MIN_SCALE + (1f - TILT_MIN_SCALE) * upright
                scaleY = scaleX
            },
            size = ICON_DP.dp,
            active = isSelected,
            tint = tint,
            fillColor = colors.navFill,
            accent = colors.accent,
            motionStateProvider = {
                if (isSelected && clock.value < 1f) partsAt(tab = tab, nowMs = clock.value * totalMs) else null
            },
        )
    }
}

/** Runs evenly from 0 to 1 when the tab is chosen; rests at 1 otherwise, also at the app's start. */
@Composable
internal fun rememberChosenClock(isSelected: Boolean, totalMs: Int): Animatable<Float, AnimationVector1D> {
    val motion = HpTheme.motion
    var hasStarted by remember { mutableStateOf(false) }
    val clock = remember(isSelected) {
        Animatable(if (isSelected && hasStarted && motion.isFull) 0f else 1f)
    }
    LaunchedEffect(clock) {
        hasStarted = true
        clock.animateTo(
            targetValue = 1f,
            animationSpec = motion.motionTween(durationMs = totalMs, easing = LinearEasing),
        )
    }
    return clock
}

/** How far the movement between [startMs] and [endMs] has come at [nowMs], eased by [easing]. */
private fun window(nowMs: Float, startMs: Int, endMs: Int, easing: Easing): Float =
    easing.transform(((nowMs - startMs) / (endMs - startMs)).coerceIn(minimumValue = 0f, maximumValue = 1f))

private fun partsAt(tab: HomeTab, nowMs: Float): HpIconMotionState = when (tab) {
    HomeTab.TODAY -> HpIconMotionState(koDraw = window(nowMs, startMs = 120, endMs = 520, TickEasing))

    HomeTab.TILES -> HpIconMotionState(
        dpScales = TILE_STARTS_MS.map { start -> popped(nowMs, start, lengthMs = 460, TILES_MIN_SCALE) },
    )

    HomeTab.JOURNAL -> HpIconMotionState(ribbonClip = window(nowMs, startMs = 180, endMs = 860, RibbonEasing))

    HomeTab.STATS -> HpIconMotionState(
        barScales = BAR_STARTS_MS.map { start -> popped(nowMs, start, lengthMs = 560, STATS_MIN_SCALE) },
    )

    HomeTab.SETTINGS -> HpIconMotionState(
        knob1Dx = -KNOB_SLIDE_UNITS * (1f - window(nowMs, startMs = 0, endMs = 500, HpEasing.SpringKnob)),
        knob2Dx = KNOB_SLIDE_UNITS * (1f - window(nowMs, startMs = 60, endMs = 560, HpEasing.SpringKnob)),
    )
}

private fun popped(nowMs: Float, startMs: Int, lengthMs: Int, minScale: Float): Float =
    minScale + (1f - minScale) * window(nowMs, startMs, startMs + lengthMs, HpEasing.SpringPop)
