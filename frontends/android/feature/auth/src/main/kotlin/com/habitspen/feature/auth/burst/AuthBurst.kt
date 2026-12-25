package com.habitspen.feature.auth.burst

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.feature.auth.parts.asShare

private const val STAGE = 2.05f
private const val BADGE = 0.32f
private const val BADGE_ICON = 0.56f
private const val BADGE_OUT = 0.16f
private const val TILT_DEGREES = -4.5f
private const val SMALLEST_EMBLEM = 0.68f
private const val BIGGEST_BADGE = 1.28f
private const val CHECK_STROKE = 2.6f
private const val HALO_GROWTH = 0.72f
private const val HALO_ALPHA = 0.55f
private const val HALO_WIDTH = 1.8f

private val SMALLEST_BADGE_SIZE = 24.dp
private val BIGGEST_BADGE_SIZE = 29.dp

/** The parts of the burst, each a share of its whole time. */
private class Span(val start: Float, val length: Float) {
    fun at(progress: Float): Float = ((progress - start) / length).asShare()
}

private val EMBLEM_POP = Span(start = 0f, length = 0.42f)
private val SHEEN = Span(start = 0.16f, length = 0.38f)
private val BADGE_POP = Span(start = 0.14f, length = 0.30f)
private val CHECK_DRAW = Span(start = 0.24f, length = 0.34f)
private val HALO = Span(start = 0.18f, length = 0.36f)

/**
 * The emblem arriving (`HpAuthSuccessBurst`): it pops and straightens, light runs across it, a tick
 * is drawn on its corner, and rings and glints leave it. [progress] runs 0 to 1 and is read while
 * drawing only; a finished burst, as shown with no motion, is [progress] staying at 1.
 */
@Composable
internal fun AuthBurst(
    progress: () -> Float,
    emblemSize: Dp,
    corners: Dp,
    modifier: Modifier = Modifier,
    emblem: @Composable BoxScope.() -> Unit,
) {
    val colors = HpTheme.colors
    val look = BurstLook(accent = colors.accent, gold = colors.gold, isDark = colors.isDark)
    Box(
        modifier = modifier
            .size(emblemSize * STAGE)
            .drawBehind { drawBurst(progress = progress(), emblem = emblemSize.toPx(), look = look) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(emblemSize)
                .graphicsLayer {
                    val pop = HpEasing.SpringPop.transform(EMBLEM_POP.at(progress()))
                    scaleX = SMALLEST_EMBLEM + (1f - SMALLEST_EMBLEM) * pop
                    scaleY = scaleX
                    rotationZ = TILT_DEGREES * (1f - pop)
                },
        ) {
            Box(
                modifier = Modifier
                    .size(emblemSize)
                    .clip(RoundedCornerShape(corners))
                    .drawWithContent {
                        drawContent()
                        drawSheen(SHEEN.at(progress()))
                    },
                contentAlignment = Alignment.Center,
                content = emblem,
            )
            Badge(progress = progress, emblemSize = emblemSize, modifier = Modifier.align(Alignment.BottomEnd))
        }
    }
}

@Composable
private fun Badge(progress: () -> Float, emblemSize: Dp, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val size = (emblemSize * BADGE).coerceIn(minimumValue = SMALLEST_BADGE_SIZE, maximumValue = BIGGEST_BADGE_SIZE)
    Box(
        modifier = modifier
            .offset(x = size * BADGE_OUT, y = size * BADGE_OUT)
            .size(size)
            .drawBehind { drawHalo(HALO.at(progress()), colors.accent) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    val pop = HpEasing.SpringStrong.transform(BADGE_POP.at(progress()))
                    scaleX = pop.coerceIn(minimumValue = 0f, maximumValue = BIGGEST_BADGE)
                    scaleY = scaleX
                }
                .background(color = colors.accent, shape = CircleShape)
                .border(width = 2.dp, color = colors.background, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(
                icon = HpUiIcons.CHECK,
                size = size * BADGE_ICON,
                tint = colors.switchKnob,
                accent = colors.switchKnob,
                strokeWidth = CHECK_STROKE,
                drawProgressProvider = { HpEasing.EaseOutCubic.transform(CHECK_DRAW.at(progress())) },
            )
        }
    }
}

private fun DrawScope.drawHalo(at: Float, accent: Color) {
    if (at <= 0f || at >= 1f) return
    drawCircle(
        color = accent.copy(alpha = HALO_ALPHA * (1f - at)),
        radius = size.width / 2f * (1f + HALO_GROWTH * at),
        style = Stroke(width = (HALO_WIDTH * (1f - at / 2f)).dp.toPx()),
    )
}

private const val SHEEN_FROM = -0.75f
private const val SHEEN_TRAVEL = 2.5f
private const val SHEEN_HALF = 0.42f
private const val SHEEN_TOP = 0.2f
private const val SHEEN_BOTTOM = 0.8f

/** A band of light running across the emblem, left to right. */
private fun DrawScope.drawSheen(at: Float) {
    if (at <= 0f || at >= 1f) return
    val middle = size.width * (SHEEN_FROM + SHEEN_TRAVEL * at)
    val half = size.width * SHEEN_HALF
    drawRect(
        brush = Brush.linearGradient(
            colorStops = SHEEN_STOPS,
            start = Offset(x = middle - half, y = size.height * SHEEN_TOP),
            end = Offset(x = middle + half, y = size.height * SHEEN_BOTTOM),
        ),
    )
}

// Reason: the stops of the sheen are a curve read as a whole; a name for each would hide it.
@Suppress("MagicNumber")
private val SHEEN_STOPS = arrayOf(
    0f to HpColors.Sheen.copy(alpha = 0f),
    0.36f to HpColors.Sheen.copy(alpha = 0.35f),
    0.54f to HpColors.Sheen.copy(alpha = 0.09f),
    0.72f to HpColors.Sheen.copy(alpha = 0.22f),
    1f to HpColors.Sheen.copy(alpha = 0f),
)
