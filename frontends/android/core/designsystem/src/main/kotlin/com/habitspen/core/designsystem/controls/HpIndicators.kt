package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import kotlin.math.roundToInt

private const val RING_DURATION_MS = 700
private const val COUNT_UP_MS = 520
private const val START_ANGLE = -90f
private const val FULL_SWEEP = 360f
private const val MAX_SCORE = 100f
private const val SMALLEST_ARC = 0.001f
private const val NO_SCORE = "–"

/**
 * The day's score in a ring (`HpScoreRing` in `hp_controls.dart`): the arc and the number run
 * together to a new [score] in [durationMs]. Without a score it shows a dash. TalkBack says [spoken].
 */
@Composable
public fun HpScoreRing(
    score: Double?,
    spoken: String,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    strokeWidth: Dp = 5.dp,
    durationMs: Int = RING_DURATION_MS,
) {
    val colors = HpTheme.colors
    val shown = animateFloatAsState(
        targetValue = (score ?: 0.0).toFloat().coerceIn(minimumValue = 0f, maximumValue = MAX_SCORE),
        animationSpec = HpTheme.motion.motionTween(durationMs = durationMs, easing = HpEasing.EaseOutCubic),
        label = "HpScoreRing",
    )
    val number by remember { derivedStateOf { shown.value.roundToInt() } }
    Box(
        modifier = modifier
            .clearAndSetSemantics { contentDescription = spoken }
            .size(size)
            .drawBehind {
                drawScoreRing(
                    fraction = shown.value / MAX_SCORE,
                    strokeWidth = strokeWidth.toPx(),
                    track = colors.line,
                    progress = colors.accent,
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = if (score == null) NO_SCORE else number.toString(),
            style = HpType.display(
                sizeSp = 17f,
                weight = FontWeight.SemiBold,
                color = if (score == null) colors.muted else colors.ink,
                lineHeightMultiple = 1f,
            ),
        )
    }
}

private fun DrawScope.drawScoreRing(fraction: Float, strokeWidth: Float, track: Color, progress: Color) {
    val radius = (size.minDimension - strokeWidth) / 2f
    drawCircle(color = track, radius = radius, style = Stroke(width = strokeWidth))
    if (fraction <= SMALLEST_ARC) return
    drawArc(
        color = progress,
        startAngle = START_ANGLE,
        sweepAngle = FULL_SWEEP * fraction,
        useCenter = false,
        topLeft = Offset(x = strokeWidth / 2f, y = strokeWidth / 2f),
        size = Size(width = size.width - strokeWidth, height = size.height - strokeWidth),
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
    )
}

/**
 * Smooth integer count-up (`HpCountUp` in `hp_controls.dart`, stage-b.md §5):
 * counts up to [value] in 520 ms under Full motion, and shows the final value at once under
 * Reduce motion or Remove animations.
 */
@Composable
public fun HpCountUp(
    value: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = HpType.numeric(sizeSp = 24f),
    color: Color = HpTheme.colors.ink,
    suffix: String = "",
) {
    val motion = HpTheme.motion
    val animated by animateIntAsState(
        targetValue = value,
        animationSpec = motion.motionTween(durationMs = COUNT_UP_MS, easing = HpEasing.EaseOut),
        label = "HpCountUp",
    )
    val formattedText = if (suffix.isEmpty()) animated.toString() else animated.toString() + suffix
    BasicText(
        text = formattedText,
        modifier = modifier,
        style = style.copy(color = color, letterSpacing = (-0.3f).sp),
    )
}
