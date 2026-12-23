package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.mixColors

private const val BURST_MS = 1_300
private const val BURST_SECONDS = 1.3f
private const val WAVES = 3
private const val WAVE_GAP = 0.18f
private const val WAVE_SECONDS = 0.90f
private const val EMBER_SECONDS = 1.45f
private const val EMBER_IN = 0.2f
private const val FLAME_SECONDS = 0.60f
private const val ART_SIZE = 24f

private val waveEasing = CubicBezierEasing(a = 0.2f, b = 0.6f, c = 0.4f, d = 1.0f)

private class Ember(val from: Float, val drift: Float, val radius: Float, val delay: Float)

private val embers = listOf(
    Ember(from = -10f, drift = -10f, radius = 2.6f, delay = 0.12f),
    Ember(from = 8f, drift = 9f, radius = 2.2f, delay = 0.24f),
    Ember(from = 0f, drift = -3f, radius = 2.0f, delay = 0.36f),
    Ember(from = -4f, drift = 12f, radius = 2.2f, delay = 0.48f),
    Ember(from = 10f, drift = -12f, radius = 1.9f, delay = 0.60f),
)

private val outerFlame: Path by lazy {
    PathParser().parsePathString(
        "M12 22c-4.4 0-7.8-2.9-7.8-7.2 0-3.8 2.2-6 3.8-7.9.3 2.2 1.3 3.2 2.5 3.5" +
            "-.6-3.1-.3-6.3 1.3-9.6 2.2 4.1 7.6 7 7.6 13.8 0 4.4-3.1 7.4-7.4 7.4z",
    ).toPath()
}

private val innerFlame: Path by lazy {
    PathParser().parsePathString(
        "M12 22c-2.2 0-3.9-1.5-3.9-3.7 0-1.9 1.2-3.1 2.2-4.1 0 1.2.6 1.9 1.6 2.2" +
            "-.3-1.6 0-3.1.9-4.7 1.3 2.2 3 3.8 3 6.6 0 2.2-1.6 3.7-3.8 3.7z",
    ).toPath()
}

private class BurstColors(val accent: Color, val gold: Color, val background: Color)

/**
 * The score ring with a small flame at its corner while the day is [perfect]
 * (`HpScoreRingCelebration`). A new number in [celebration] plays the burst once: three rings run
 * outwards, five embers rise, the flame pops in. Under Reduce motion the flame is simply there.
 */
@Composable
public fun HpCelebrationRing(
    score: Double?,
    spoken: String,
    perfect: Boolean,
    celebration: Int,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    // What had been celebrated before this ring came on screen isn't celebrated again.
    val first = remember { celebration }
    val burst = remember(celebration) { Animatable(if (celebration > first && motion.isFull) 0f else 1f) }
    LaunchedEffect(burst) {
        burst.animateTo(targetValue = 1f, animationSpec = motion.motionTween(BURST_MS, easing = LinearEasing))
    }
    Box(modifier = modifier.size(56.dp)) {
        HpScoreRing(score = score, spoken = spoken)
        if (perfect) {
            val palette = BurstColors(accent = colors.accent, gold = colors.gold, background = colors.background)
            Spacer(
                modifier = Modifier.matchParentSize().drawBehind {
                    val seconds = burst.value.takeIf { it < 1f }?.let { it * BURST_SECONDS }
                    if (seconds != null) {
                        drawWaves(seconds, palette)
                        drawEmbers(seconds, palette)
                    }
                    drawBadge(seconds, palette)
                },
            )
        }
    }
}

private fun DrawScope.drawWaves(seconds: Float, palette: BurstColors) {
    for (i in 0 until WAVES) {
        val passed = (seconds - i * WAVE_GAP) / WAVE_SECONDS
        if (passed !in 0f..1f) continue
        val t = waveEasing.transform(passed)
        drawCircle(
            color = palette.accent,
            radius = (27f + 18f * t).dp.toPx(),
            alpha = 0.65f * (1f - t),
            style = Stroke(width = (2.4f - 1.2f * t).dp.toPx()),
        )
    }
}

private fun DrawScope.drawEmbers(seconds: Float, palette: BurstColors) {
    for (ember in embers) {
        val passed = (seconds - ember.delay) / EMBER_SECONDS
        if (passed !in 0f..1f) continue
        val t = EaseOut.transform(passed)
        val alpha = if (t < EMBER_IN) t / EMBER_IN else 1f - (t - EMBER_IN) / (1f - EMBER_IN)
        drawCircle(
            color = palette.gold,
            radius = (ember.radius * (1f - 0.55f * t)).dp.toPx(),
            center = center + Offset(
                x = (ember.from + ember.drift * t).dp.toPx(),
                y = -(6f + 28f * t).dp.toPx(),
            ),
            alpha = alpha.coerceIn(minimumValue = 0f, maximumValue = 1f),
        )
    }
}

/** The two-tone flame on the ring's lower right, on a round patch of the background. */
private fun DrawScope.drawBadge(seconds: Float?, palette: BurstColors) {
    val passed = ((seconds ?: FLAME_SECONDS) / FLAME_SECONDS).coerceAtMost(1f)
    val scale = if (passed < 1f) 0.25f + 0.75f * HpEasing.SpringTick.transform(passed) else 1f
    val alpha = (passed / 0.35f).coerceAtMost(1f)
    val middle = Offset(x = size.width - 5.dp.toPx(), y = size.height - 5.dp.toPx())
    withTransform({
        translate(left = middle.x, top = middle.y)
        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
    }) {
        drawCircle(
            color = palette.background,
            radius = 9.5.dp.toPx(),
            center = Offset.Zero,
            alpha = 0.92f * alpha,
        )
        val art = 15.dp.toPx() / ART_SIZE
        val corner = Offset(x = -7.5.dp.toPx(), y = -8.5.dp.toPx())
        withTransform({
            translate(left = corner.x, top = corner.y)
            scale(scaleX = art, scaleY = art, pivot = Offset.Zero)
        }) {
            drawPath(path = outerFlame, color = palette.accent, alpha = alpha)
            drawPath(
                path = innerFlame,
                color = mixColors(start = palette.accent, stop = Color.White, fraction = 0.52f),
                alpha = alpha,
            )
        }
    }
}
