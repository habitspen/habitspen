package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import kotlin.math.roundToInt

private const val ROLL_MS = 380
private const val ROLL_DISTANCE = 0.85f
private const val OLD_FADES_FASTER = 1.4f

/** A number on its way from [from] to [to]; both are the same at rest. */
@Stable
private class Roll(initial: Int) {
    var from: Int by mutableIntStateOf(initial)
        private set
    var to: Int by mutableIntStateOf(initial)
        private set
    private val clock = Animatable(1f)
    val progress: Float get() = clock.value

    suspend fun rollTo(value: Int, motion: HpMotion, delayMs: Int) {
        if (value != to && motion.isFull) {
            clock.snapTo(0f)
            from = to
            to = value
            val spec = motion.motionTween<Float>(ROLL_MS, easing = HpEasing.EaseOutCubic, delayMs = delayMs)
            clock.animateTo(targetValue = 1f, animationSpec = spec)
        }
        from = value
        to = value
    }
}

/**
 * A whole number that rolls like an odometer when it changes (`HpRollingNumber` in
 * `hp_controls.dart`): only the digits that differ move, up for more and down for less, in 380 ms
 * after [delayMs]. Without full motion it simply changes. [suffix] stands still behind it.
 */
@Composable
public fun HpRollingNumber(
    value: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = HpType.numeric(sizeSp = 16f),
    color: Color = HpTheme.colors.ink,
    suffix: String = "",
    delayMs: Int = 0,
) {
    val motion = HpTheme.motion
    val roll = remember { Roll(value) }
    LaunchedEffect(value) { roll.rollTo(value = value, motion = motion, delayMs = delayMs) }
    val resolved = style.copy(color = color)
    if (roll.from == roll.to) {
        BasicText(
            text = roll.to.toString() + suffix,
            modifier = modifier,
            style = resolved,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    val spoken = value.toString() + suffix
    val width = maxOf(a = roll.from.toString().length, b = roll.to.toString().length)
    val old = roll.from.toString().padStart(width)
    val new = roll.to.toString().padStart(width)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken }.clipToBounds(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until width) {
            if (old[i] == new[i]) {
                BasicText(text = new[i].toString(), style = resolved, softWrap = false)
            } else {
                RollingDigit(old = old[i], new = new[i], up = roll.to >= roll.from, style = resolved) { roll.progress }
            }
        }
        if (suffix.isNotEmpty()) BasicText(text = suffix, style = resolved, maxLines = 1)
    }
}

/** An empty slot has no digit. */
private fun slotText(digit: Char): String = if (digit == ' ') "" else digit.toString()

/** The old digit slides out and fades while the new one comes in; the slot's width goes along. */
@Composable
private fun RollingDigit(old: Char, new: Char, up: Boolean, style: TextStyle, progress: () -> Float) {
    val direction = if (up) 1f else -1f
    Layout(
        content = {
            BasicText(text = slotText(old), style = style, softWrap = false)
            BasicText(text = slotText(new), style = style, softWrap = false)
        },
    ) { measurables, constraints ->
        val (before, after) = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val t = progress()
        val shift = style.fontSize.toPx() * ROLL_DISTANCE
        val width = before.width + (after.width - before.width) * t
        layout(width = width.roundToInt(), height = maxOf(a = before.height, b = after.height)) {
            before.placeWithLayer(x = 0, y = 0) {
                alpha = (1f - t * OLD_FADES_FASTER).coerceAtLeast(0f)
                translationY = -direction * shift * t
            }
            after.placeWithLayer(x = 0, y = 0) {
                alpha = t
                translationY = direction * shift * (1f - t)
            }
        }
    }
}
