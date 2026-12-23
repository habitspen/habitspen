package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import kotlin.math.PI
import kotlin.math.sin

private const val IGNITE_MS = 700
private const val OUT_MS = 450
private const val GROW_MS = 380f
private const val LIGHT_MS = 280f
private const val BLOOM_MS = 220f
private const val UNLIT_ALPHA = 0.68f
private const val ROLL_DELAY_MS = 120
private const val FLAME_GRID = 24f
private const val STREAK_SP = 15.5f
private const val STREAK_LINE = 1.15f
private val FLAME_SIZE = 17.dp
private val GLOW_OVERHANG = 9.dp

private val FlameOuter = Color(0xFFEA580C)
private val FlameMiddle = Color(0xFFF97316)
private val FlameCore = Color(0xFFFDE047)
private val FlameGlow = Color(0xFFFB923C)
private val UnlitOnTint = Color(0xFF52525B)

/** The flame's three layers on a 24 × 24 grid, from the outside in (`_StreakFlamePainter`). */
private val flameLayers: List<Pair<Path, Color>> by lazy {
    listOf(
        "M12 22c-4.7 0-8-3.2-8-7.8 0-3.8 2.1-6.2 3.8-8.1.3 2.1 1.3 3.1 2.4 3.4" +
            "-.6-3-.2-6.1 1.4-9.1 2.4 3.9 7.8 6.8 7.8 13.8 0 4.6-3.1 7.8-7.4 7.8z" to FlameOuter,
        "M12 22c-3.1 0-5.4-2.1-5.4-5.2 0-2.5 1.5-4.1 2.7-5.4.2 1.5.9 2.2 1.8 2.4" +
            "-.4-2.1-.1-4.1 1.0-6.1 1.7 2.8 4.7 4.8 4.7 9.1 0 3.1-2.1 5.2-4.8 5.2z" to FlameMiddle,
        "M12 21.5c-1.7 0-3-1.2-3-2.9 0-1.5.9-2.5 1.8-3.4.2.9.6 1.3 1.2 1.5" +
            "-.2-1.1 0-2.2.7-3.3 1.0 1.6 2.3 2.8 2.3 5.2 0 1.7-1.3 2.9-3 2.9z" to FlameCore,
    ).map { (data, color) -> PathParser().parsePathString(data).toPath() to color }
}

/** How the flame looks at one moment. */
private class FlameLook(
    val grey: Float,
    val alpha: Float,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val glow: Float = 0f,
)

private fun igniting(ms: Float): FlameLook {
    val light = segment(ms, from = 0f, to = LIGHT_MS, easing = EaseOut)
    val grow = segment(ms, from = 0f, to = GROW_MS, easing = HpEasing.EaseOutCubic)
    val flicker = segment(ms, from = GROW_MS, to = IGNITE_MS.toFloat(), easing = LinearEasing)
    // One settling flicker: 1 -> 1.06 -> 0.98 -> 1.
    val settle = 0.06f * sin(flicker * PI.toFloat()) * (1f - flicker) -
        0.02f * sin(flicker * 2f * PI.toFloat()) * flicker
    val bloom = segment(ms, from = 0f, to = BLOOM_MS, easing = EaseOut)
    val fade = segment(ms, from = BLOOM_MS, to = IGNITE_MS.toFloat(), easing = EaseInOut)
    return FlameLook(
        grey = 1f - light,
        alpha = UNLIT_ALPHA + (1f - UNLIT_ALPHA) * light,
        scaleX = 0.85f + 0.15f * grow,
        scaleY = 0.6f + 0.4f * grow + settle,
        glow = bloom * (1f - fade),
    )
}

private fun goingOut(progress: Float): FlameLook {
    val e = HpEasing.EaseInOutCubic.transform(progress)
    val dip = sin(e * PI.toFloat())
    return FlameLook(
        grey = e,
        alpha = 1f - (1f - UNLIT_ALPHA) * e,
        scaleX = 1f - 0.06f * dip,
        scaleY = 1f - 0.15f * dip,
    )
}

private fun flameLook(lit: Boolean, progress: Float): FlameLook = when {
    progress >= 1f -> FlameLook(grey = if (lit) 0f else 1f, alpha = if (lit) 1f else UNLIT_ALPHA)
    lit -> igniting(progress * IGNITE_MS)
    else -> goingOut(progress)
}

/** [color] without its colour, by the eye's brightness (Rec. 709), as far as [amount]. */
private fun greyed(color: Color, amount: Float): Color {
    if (amount <= 0f) return color
    val grey = 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
    return Color(
        red = color.red + (grey - color.red) * amount,
        green = color.green + (grey - color.green) * amount,
        blue = color.blue + (grey - color.blue) * amount,
    )
}

private fun DrawScope.drawFlame(look: FlameLook) {
    if (look.glow > 0.01f) {
        val glowSize = size.width + GLOW_OVERHANG.toPx() * 2f
        val middle = Offset(x = center.x, y = center.y + glowSize * 0.06f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to FlameGlow.copy(alpha = 0.42f * look.glow),
                0.45f to FlameCore.copy(alpha = 0.16f * look.glow),
                1f to FlameGlow.copy(alpha = 0f),
                center = center,
                radius = glowSize / 2f,
            ),
            radius = glowSize / 2f,
            center = middle,
        )
    }
    scale(scaleX = look.scaleX, scaleY = look.scaleY, pivot = Offset(x = center.x, y = size.height)) {
        scale(scale = size.width / FLAME_GRID, pivot = Offset.Zero) {
            for ((path, color) in flameLayers) {
                drawPath(path = path, color = greyed(color, look.grey), alpha = look.alpha)
            }
        }
    }
}

/**
 * The flame alone (`_StreakFlameGlyph`). It lights up in 700 ms and goes out in 450 ms when [lit]
 * changes; what it shows first is at rest.
 */
@Composable
public fun HpFlame(lit: Boolean, modifier: Modifier = Modifier, size: Dp = FLAME_SIZE) {
    val clock = rememberSwitchClock(on = lit, onMs = IGNITE_MS, offMs = OUT_MS)
    Box(modifier = modifier.size(size).drawBehind { drawFlame(flameLook(clock.on, clock.progress)) })
}

/**
 * A habit's streak on its Tile (`TodayHabitStreak`): the flame and the number of days, which rolls
 * a moment after the flame. [onTintedLight] darkens an unlit number on a Tile tinted by its habit.
 */
@Composable
public fun HpStreak(count: Int, lit: Boolean, modifier: Modifier = Modifier, onTintedLight: Boolean = false) {
    val colors = HpTheme.colors
    val spoken = pluralStringResource(id = R.plurals.ds_day_streak, count = count, count)
    val color = when {
        lit -> colors.ink
        onTintedLight -> UnlitOnTint
        else -> colors.muted
    }
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        HpFlame(lit = lit)
        HpRollingNumber(
            value = count,
            style = HpType.body(
                sizeSp = STREAK_SP,
                weight = FontWeight.Bold,
                lineHeightMultiple = STREAK_LINE,
                tabular = true,
            ),
            color = color,
            delayMs = ROLL_DELAY_MS,
        )
    }
}
