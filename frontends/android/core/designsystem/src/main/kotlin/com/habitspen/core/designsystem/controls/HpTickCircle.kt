package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.EaseOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpTheme

private const val TICK_ON_MS = 520
private const val TICK_OFF_MS = 220
private const val TICK_PRESSED_SCALE = 0.92f
private const val TICK_PRESS_MS = 120
private const val CHECK_SHARE = 0.48f
private const val CHECK_STROKE = 2.1f
private const val DISABLED_ALPHA = 0.45f
private val OUTLINE = 1.75.dp
private val HALO_STROKE = 2.dp

/** The circle at one moment: how full, how much of the check is drawn, its halo and size. */
private class TickLook(
    val fill: Float,
    val draw: Float,
    val checkAlpha: Float = 1f,
    val halo: Float = 1f,
    val scale: Float = 1f,
)

private fun tickLook(done: Boolean, progress: Float): TickLook {
    if (!done) {
        val fill = 1f - HpEasing.EaseInOutCubic.transform(progress)
        return TickLook(
            fill = fill,
            draw = if (fill > 0f) 1f else 0f,
            checkAlpha = (1f - progress * 1.8f).coerceAtLeast(0f),
        )
    }
    if (progress >= 1f) return TickLook(fill = 1f, draw = 1f)
    val ms = progress * TICK_ON_MS
    val scale = when {
        ms < 90f -> 1f - 0.08f * segment(ms, from = 0f, to = 90f, easing = EaseOut)
        ms < 260f -> 0.92f + 0.11f * segment(ms, from = 90f, to = 260f, easing = HpEasing.EaseOutCubic)
        else -> 1.03f - 0.03f * segment(ms, from = 260f, to = 420f, easing = HpEasing.EaseInOutCubic)
    }
    return TickLook(
        fill = segment(ms, from = 0f, to = 260f, easing = HpEasing.EaseOutCubic),
        draw = segment(ms, from = 80f, to = 380f, easing = HpEasing.EaseOutCubic),
        halo = segment(ms, from = 0f, to = 450f, easing = HpEasing.EaseOutCubic),
        scale = scale,
    )
}

private fun DrawScope.drawTick(look: TickLook, color: Color, outline: Color) {
    val radius = size.minDimension / 2f
    if (look.fill < 1f) {
        val stroke = OUTLINE.toPx()
        drawCircle(color = outline, radius = radius - stroke / 2f, style = Stroke(width = stroke))
    }
    if (look.fill > 0f) drawCircle(color = color, radius = radius * look.fill)
    if (look.halo < 1f) {
        drawCircle(
            color = color,
            radius = radius * (1f + 0.45f * look.halo),
            alpha = 0.38f * (1f - look.halo),
            style = Stroke(width = HALO_STROKE.toPx() * (1f - 0.5f * look.halo)),
        )
    }
}

/**
 * The circle that ticks a habit (`HpTickCircle` in `hp_controls.dart`, stage-b.md §5): on ticking it
 * fills from the middle, draws the check and sends out a halo in 520 ms; un-ticking takes 220 ms. It
 * tells TalkBack "done" or "not done" as its state. The screen decides about vibration.
 */
@Composable
public fun HpTickCircle(
    done: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 40.dp,
    activeColor: Color = HpTheme.colors.accent,
    checkColor: Color = HpTheme.colors.switchKnob,
    contentDescription: String? = null,
    enabled: Boolean = true,
    dimmed: Boolean = !enabled,
    pressedScale: Float = TICK_PRESSED_SCALE,
    isHeld: Boolean = false,
) {
    val state = stringResource(if (done) R.string.ds_tick_done else R.string.ds_tick_not_done)
    Box(
        modifier = modifier
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
                stateDescription = state
                toggleableState = if (done) ToggleableState.On else ToggleableState.Off
            }
            .hpPress(
                onClick = onToggle,
                enabled = enabled,
                pressedScale = pressedScale,
                durationMs = TICK_PRESS_MS,
                haptic = null,
                role = Role.Checkbox,
                isHeld = isHeld,
            ),
        contentAlignment = Alignment.Center,
    ) {
        HpTickFace(
            done = done,
            diameter = diameter,
            activeColor = activeColor,
            checkColor = checkColor,
            modifier = Modifier.graphicsLayer { alpha = if (dimmed) DISABLED_ALPHA else 1f },
        )
    }
}

/** What [HpTickCircle] looks like, without its press. */
@Composable
public fun HpTickFace(
    done: Boolean,
    modifier: Modifier = Modifier,
    diameter: Dp = 40.dp,
    activeColor: Color = HpTheme.colors.accent,
    checkColor: Color = HpTheme.colors.switchKnob,
) {
    val outline = HpTheme.colors.lineStrong
    val clock = rememberSwitchClock(on = done, onMs = TICK_ON_MS, offMs = TICK_OFF_MS)
    val showsCheck by remember(clock) { derivedStateOf { clock.on || clock.progress < 1f } }
    Box(
        modifier = modifier
            .size(diameter)
            .graphicsLayer {
                val scale = tickLook(clock.on, clock.progress).scale
                scaleX = scale
                scaleY = scale
            }
            .drawBehind { drawTick(tickLook(clock.on, clock.progress), activeColor, outline) },
        contentAlignment = Alignment.Center,
    ) {
        if (showsCheck) {
            HpIcon(
                icon = HpUiIcons.CHECK,
                modifier = Modifier.graphicsLayer { alpha = checkAlpha(clock) },
                size = diameter * CHECK_SHARE,
                active = true,
                tint = checkColor,
                accent = checkColor,
                strokeWidth = CHECK_STROKE,
                drawProgressProvider = { if (clock.on) tickLook(true, clock.progress).draw else 1f },
            )
        }
    }
}

/** The check shows only once its circle has begun to fill. */
private fun checkAlpha(clock: SwitchClock): Float {
    val look = tickLook(clock.on, clock.progress)
    return if (look.fill > 0f && look.draw > 0f) look.checkAlpha else 0f
}
