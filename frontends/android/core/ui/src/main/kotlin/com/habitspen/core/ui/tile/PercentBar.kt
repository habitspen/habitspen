package com.habitspen.core.ui.tile

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.ui.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val FULL = 100
private const val STEP = 5
private const val TICK_EVERY = 10
private const val CATCH_UP_MS = 100
private const val RELEASE_MS = 180
private const val OUTSIDE_MS = 220
private const val COUNT_MS = 280
private const val LOCKED_ALPHA = 0.55f
private const val SAME = 0.0001f
private val TOUCH_HEIGHT = 48.dp
private val BAR_HEIGHT = 28.dp
private val BAR_RADIUS = 14.dp

private fun snap(fraction: Float): Int =
    ((fraction * FULL / STEP).roundToInt() * STEP).coerceIn(minimumValue = 0, maximumValue = FULL)

/**
 * How far the bar is filled. While a finger drags, the fill follows it exactly and only the number
 * goes in steps of 5; let go, it glides to the step that is saved.
 */
@Stable
private class PercentFill(initial: Int, private val scope: CoroutineScope) {
    private var from by mutableFloatStateOf(initial / FULL.toFloat())
    private var to by mutableFloatStateOf(from)
    private var eased by mutableFloatStateOf(1f)
    private var glide: Job? = null
    private var step: Int? = null

    val value: Float get() = (from + (to - from) * eased).coerceIn(minimumValue = 0f, maximumValue = 1f)
    val isDragging: Boolean get() = step != null

    fun glideTo(target: Float, motion: HpMotion, ms: Int, easing: Easing) {
        if (abs(target - to) < SAME) return
        val start = value
        glide?.cancel()
        from = start
        to = target
        eased = if (motion.isFull) 0f else 1f
        if (!motion.isFull) return
        glide = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = motion.motionTween(durationMs = ms, easing = easing),
            ) { at, _ -> eased = at }
        }
    }

    /** The finger is at [fraction]; returns true when it crossed a full ten. */
    fun follow(fraction: Float, onStep: (Int) -> Unit): Boolean {
        if (glide?.isActive == true) to = fraction else settleAt(fraction)
        val next = snap(fraction)
        val before = step
        if (next == before) return false
        step = next
        onStep(next)
        return before != null && before / TICK_EVERY != next / TICK_EVERY
    }

    fun letGo(): Int? = step.also { step = null }

    private fun settleAt(fraction: Float) {
        from = fraction
        to = fraction
        eased = 1f
    }
}

private const val NEARLY_FULL = 0.97f
private const val HARDLY_SEEN = 0.01f

private fun DrawScope.drawBar(fill: Float, track: Color, color: Color) {
    val height = BAR_HEIGHT.toPx()
    val top = (size.height - height) / 2f
    val round = CornerRadius(BAR_RADIUS.toPx())
    val bar = RoundRect(
        left = 0f,
        top = top,
        right = size.width,
        bottom = top + height,
        cornerRadius = round,
    )
    val width = size.width * fill
    clipPath(Path().apply { addRoundRect(bar) }) {
        drawRect(color = track, topLeft = Offset(x = 0f, y = top), size = Size(width = size.width, height = height))
        if (width <= 0f) return@clipPath
        // From 97% on the fill deepens and the edge fades, so 100% never jumps.
        val full = ((fill - NEARLY_FULL) / (1f - NEARLY_FULL)).coerceIn(minimumValue = 0f, maximumValue = 1f)
        drawRect(
            color = color,
            topLeft = Offset(x = 0f, y = top),
            size = Size(width = width, height = height),
            alpha = 0.18f + 0.20f * full,
        )
        val edge = (1f - full) * (width / 6.dp.toPx()).coerceAtMost(1f)
        if (edge > HARDLY_SEEN) {
            drawRoundRect(
                color = color,
                topLeft = Offset(x = (width - 3.dp.toPx()).coerceAtLeast(0f), y = top + 5.dp.toPx()),
                size = Size(width = 3.dp.toPx(), height = height - 10.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx()),
                alpha = edge,
            )
        }
    }
}

/** A tap sets the step under the finger; a drag along the bar follows it. */
private suspend fun PointerInputScope.detectPercent(
    onTap: (Float) -> Unit,
    onStart: (Float) -> Unit,
    onMove: (Float) -> Unit,
    onEnd: () -> Unit,
) {
    fun fraction(x: Float) = (x / size.width.coerceAtLeast(1)).coerceIn(minimumValue = 0f, maximumValue = 1f)
    awaitEachGesture {
        val down = awaitFirstDown()
        var last = down.position.x
        val dragged = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
            last = change.position.x
            change.consume()
        }
        if (dragged != null) {
            onStart(fraction(last))
            horizontalDrag(dragged.id) { change ->
                change.consume()
                onMove(fraction(change.position.x))
            }
            onEnd()
        } else {
            val up = currentEvent.changes.firstOrNull { it.id == down.id }
            if (up != null && !up.pressed && !up.isConsumed) {
                up.consume()
                onTap(fraction(up.position.x))
            }
        }
    }
}

/**
 * The percentage bar (`_PercentFillBar`): 28 dp drawn, 48 dp to touch, in steps of 5. [onDrag] tells
 * each step while a finger is on it, [onCommit] the one to save. TalkBack changes it by 5.
 */
@Composable
internal fun PercentBar(
    habitName: String,
    value: Int,
    color: Color,
    locked: Boolean,
    onDrag: (Int) -> Unit,
    onCommit: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = HpTheme.colors.tint
    val motion by rememberUpdatedState(HpTheme.motion)
    val haptics by rememberUpdatedState(HpTheme.haptics)
    val drag by rememberUpdatedState(onDrag)
    val commit by rememberUpdatedState(onCommit)
    val scope = rememberCoroutineScope()
    val fill = remember(scope) { PercentFill(initial = value, scope = scope) }
    val spoken = stringResource(R.string.ui_percent_progress_cd, habitName)
    val percent = stringResource(R.string.ui_percent_value, value)
    LaunchedEffect(value) {
        if (!fill.isDragging) {
            fill.glideTo(value / FULL.toFloat(), motion, ms = OUTSIDE_MS, easing = HpEasing.EaseSlide)
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TOUCH_HEIGHT)
            // A stop of its own for a screen reader, inside a Tile that is one.
            .semantics(mergeDescendants = true) {}
            .clearAndSetSemantics {
                contentDescription = spoken
                stateDescription = percent
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = value.toFloat(),
                    range = 0f..FULL.toFloat(),
                    steps = FULL / STEP - 1,
                )
                if (locked) {
                    disabled()
                } else {
                    setProgress { asked ->
                        commit(snap(asked / FULL))
                        true
                    }
                }
            }
            .pointerInput(locked) {
                if (locked) return@pointerInput
                val follow = { at: Float -> if (fill.follow(at) { drag(it) }) haptics.light() }
                detectPercent(
                    onTap = { commit(snap(it)) },
                    onStart = { at ->
                        fill.glideTo(at, motion, ms = CATCH_UP_MS, easing = HpEasing.EaseOutCubic)
                        follow(at)
                    },
                    onMove = follow,
                    onEnd = {
                        fill.letGo()?.let { step ->
                            fill.glideTo(step / FULL.toFloat(), motion, ms = RELEASE_MS, easing = HpEasing.EaseOutCubic)
                            commit(step)
                        }
                    },
                )
            }
            .graphicsLayer { alpha = if (locked) LOCKED_ALPHA else 1f }
            .drawBehind { drawBar(fill = fill.value, track = track, color = color) },
    )
}

/** The percentage in figures; it counts to a new value unless a finger is dragging it. */
@Composable
internal fun PercentText(value: Int, color: Color, isDragging: Boolean, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val shown by animateIntAsState(
        targetValue = value,
        animationSpec = HpTheme.motion.motionTween(
            durationMs = if (isDragging) 0 else COUNT_MS,
            easing = HpEasing.EaseOutCubic,
        ),
        label = "PercentText",
    )
    val full = shown >= FULL
    val sign = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold)
    BasicText(
        text = buildAnnotatedString {
            append(shown.toString())
            withStyle(
                SpanStyle(
                    color = if (full) color else colors.muted,
                    fontFamily = sign.fontFamily,
                    fontSize = sign.fontSize,
                    letterSpacing = sign.letterSpacing,
                ),
            ) { append('%') }
        },
        modifier = modifier,
        maxLines = 1,
        softWrap = false,
        style = HpType.display(
            sizeSp = 21f,
            weight = FontWeight.SemiBold,
            color = if (full) color else colors.ink,
            letterSpacingSp = -0.4f,
            lineHeightMultiple = 1f,
        ),
    )
}
