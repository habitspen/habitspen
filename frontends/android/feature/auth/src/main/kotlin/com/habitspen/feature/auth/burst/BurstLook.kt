package com.habitspen.feature.auth.burst

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.feature.auth.parts.asShare
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The colours the burst is drawn in. */
internal class BurstLook(val accent: Color, val gold: Color, val isDark: Boolean)

/** A ring leaving the emblem; radii are shares of the emblem's size. */
private class Ring(
    val start: Float,
    val length: Float,
    val from: Float,
    val growth: Float,
    val alpha: Float,
    val width: Float,
    val isGold: Boolean,
)

/** A small spark drifting outwards. */
private class Glint(
    val angle: Float,
    val isDiamond: Boolean,
    val isGold: Boolean,
    val size: Float,
    val reach: Float,
    val delay: Float,
)

// Reason: a table of the numbers Flutter draws with, read across and not one by one.
@Suppress("MagicNumber")
private val RINGS = listOf(
    Ring(start = 0.04f, length = 0.46f, from = 0.48f, growth = 0.54f, alpha = 0.60f, width = 2.6f, isGold = false),
    Ring(start = 0.14f, length = 0.50f, from = 0.50f, growth = 0.58f, alpha = 0.48f, width = 2.0f, isGold = true),
    Ring(start = 0.25f, length = 0.52f, from = 0.54f, growth = 0.62f, alpha = 0.32f, width = 1.5f, isGold = false),
)

// Reason: a drawing's own measures, read as a table; names would only repeat the columns.
@Suppress("MagicNumber")
private val GLINTS = listOf(
    Glint(angle = -2.44f, isDiamond = true, isGold = false, size = 6.2f, reach = 0.44f, delay = 0.06f),
    Glint(angle = -1.62f, isDiamond = false, isGold = true, size = 3.2f, reach = 0.38f, delay = 0.10f),
    Glint(angle = -0.92f, isDiamond = true, isGold = true, size = 5.4f, reach = 0.42f, delay = 0.08f),
    Glint(angle = -0.22f, isDiamond = false, isGold = false, size = 3.0f, reach = 0.36f, delay = 0.13f),
    Glint(angle = 0.48f, isDiamond = true, isGold = false, size = 5.0f, reach = 0.40f, delay = 0.11f),
    Glint(angle = 1.46f, isDiamond = false, isGold = true, size = 3.1f, reach = 0.36f, delay = 0.14f),
    Glint(angle = 2.08f, isDiamond = true, isGold = true, size = 5.4f, reach = 0.44f, delay = 0.09f),
    Glint(angle = 2.74f, isDiamond = false, isGold = false, size = 2.9f, reach = 0.34f, delay = 0.12f),
)

private val RING_EASING = CubicBezierEasing(a = 0.18f, b = 0.72f, c = 0.28f, d = 1.0f)

private const val AURA_PEAK_DARK = 0.32f
private const val AURA_PEAK = 0.22f
private const val AURA_REST_DARK = 0.12f
private const val AURA_REST = 0.09f
private const val AURA_PEAKS_AT = 0.32f
private const val AURA_STARTS_AT = 0.02f
private const val AURA_SMALL = 0.86f
private const val AURA_GROWTH = 0.16f
private const val AURA_MIDDLE = 0.55f
private const val AURA_MIDDLE_ALPHA = 0.46f
private const val SHIMMER_PEAK = 0.12f
private const val SHIMMER_REACH = 0.38f
private const val SHIMMER_GOLD = 0.35f
private const val FAINTEST = 0.005f
private const val RING_THINNING = 0.65f
private const val THINNEST_RING = 0.5f
private const val THICKEST_RING = 3f
private const val GLINT_TIME = 0.58f
private const val GLINT_APPEARS = 0.20f
private const val GLINT_ALPHA = 0.96f
private const val GLINT_FROM = 0.50f
private const val GLINT_DRIFT = 0.08f
private const val GLINT_SMALL = 0.58f
private const val GLINT_BIG = 0.52f
private const val GLINT_SHRINKS = 0.45f

/** The soft light behind the emblem, and while it arrives the rings and glints around it. */
internal fun DrawScope.drawBurst(progress: Float, emblem: Float, look: BurstLook) {
    val isAtRest = progress >= 1f
    drawAura(progress, emblem, look, isAtRest)
    if (isAtRest) return
    RINGS.forEach { drawRing(it, progress, emblem, look) }
    GLINTS.forEach { drawGlint(it, progress, emblem, look) }
}

private fun DrawScope.drawAura(progress: Float, emblem: Float, look: BurstLook, isAtRest: Boolean) {
    val peak = if (look.isDark) AURA_PEAK_DARK else AURA_PEAK
    val rest = if (look.isDark) AURA_REST_DARK else AURA_REST
    val alpha = when {
        isAtRest -> rest

        progress < AURA_PEAKS_AT -> peak * HpEasing.FlutterEaseOut.transform(
            ((progress - AURA_STARTS_AT) / (AURA_PEAKS_AT - AURA_STARTS_AT)).asShare(),
        )

        else -> peak - (peak - rest) * (progress - AURA_PEAKS_AT) / (1f - AURA_PEAKS_AT)
    }
    if (alpha <= FAINTEST) return
    val radius = emblem * (
        AURA_SMALL + AURA_GROWTH * HpEasing.FlutterEaseOut.transform(
            progress.asShare(),
        )
    )
    val shimmer = if (isAtRest) {
        0f
    } else {
        1f - (
            abs(
                progress - SHIMMER_PEAK,
            ) / SHIMMER_REACH
        ).asShare()
    }
    val middle = lerp(start = look.accent, stop = look.gold, fraction = SHIMMER_GOLD * shimmer)
    drawCircle(
        brush = Brush.radialGradient(
            0f to look.accent.copy(alpha = alpha),
            AURA_MIDDLE to middle.copy(alpha = alpha * AURA_MIDDLE_ALPHA),
            1f to look.accent.copy(alpha = 0f),
            center = center,
            radius = radius,
        ),
        radius = radius,
    )
}

private fun DrawScope.drawRing(ring: Ring, progress: Float, emblem: Float, look: BurstLook) {
    if (progress < ring.start || progress > ring.start + ring.length) return
    val at = RING_EASING.transform(
        ((progress - ring.start) / ring.length).asShare(),
    )
    val alpha = ring.alpha * (1f - at)
    if (alpha <= FAINTEST) return
    drawCircle(
        color = (if (ring.isGold) look.gold else look.accent).copy(alpha = alpha),
        radius = emblem * (ring.from + ring.growth * at),
        style = Stroke(width = ringWidth(ring, at).dp.toPx()),
    )
}

private fun ringWidth(ring: Ring, at: Float): Float =
    (ring.width * (1f - RING_THINNING * at)).coerceIn(minimumValue = THINNEST_RING, maximumValue = THICKEST_RING)

private fun DrawScope.drawGlint(glint: Glint, progress: Float, emblem: Float, look: BurstLook) {
    if (progress < glint.delay || progress > glint.delay + GLINT_TIME) return
    val at = HpEasing.EaseOutCubic.transform(
        ((progress - glint.delay) / GLINT_TIME).asShare(),
    )
    val alpha = if (at < GLINT_APPEARS) at / GLINT_APPEARS else 1f - (at - GLINT_APPEARS) / (1f - GLINT_APPEARS)
    if (alpha <= FAINTEST) return
    val distance = emblem * (GLINT_FROM + glint.reach * at)
    val angle = glint.angle + GLINT_DRIFT * at
    val middle = center + Offset(x = cos(angle) * distance, y = sin(angle) * distance)
    val color = (if (glint.isGold) look.gold else look.accent).copy(
        alpha = (alpha * GLINT_ALPHA).asShare(),
    )
    val reach = (glint.size * (GLINT_SMALL + GLINT_BIG * (1f - at * GLINT_SHRINKS))).dp.toPx()
    if (glint.isDiamond) {
        drawPath(path = star(middle, reach), color = color)
    } else {
        drawCircle(color = color, radius = reach, center = middle)
    }
}

/** A four-pointed star with hollow sides. */
private fun star(middle: Offset, reach: Float): Path = Path().apply {
    moveTo(x = middle.x, y = middle.y - reach)
    quadraticTo(x1 = middle.x, y1 = middle.y, x2 = middle.x + reach, y2 = middle.y)
    quadraticTo(x1 = middle.x, y1 = middle.y, x2 = middle.x, y2 = middle.y + reach)
    quadraticTo(x1 = middle.x, y1 = middle.y, x2 = middle.x - reach, y2 = middle.y)
    quadraticTo(x1 = middle.x, y1 = middle.y, x2 = middle.x, y2 = middle.y - reach)
    close()
}
