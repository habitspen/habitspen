package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme

private const val TURN_MS = 1100
private const val FULL_TURN = 360f
private const val ARC = 270f

/** A small turning arc for work that takes a moment. It stands still when nothing may move. */
@Composable
public fun HpSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    strokeWidth: Dp = 2.dp,
    color: Color = HpTheme.colors.ink,
) {
    val motion = HpTheme.motion
    val angle = if (motion.isNone) {
        null
    } else {
        rememberInfiniteTransition(label = "HpSpinner").animateFloat(
            initialValue = 0f,
            targetValue = FULL_TURN,
            animationSpec = motion.turning(TURN_MS),
            label = "HpSpinnerAngle",
        )
    }
    Spacer(
        modifier = modifier.size(size).drawBehind {
            val stroke = strokeWidth.toPx()
            drawArc(
                color = color,
                startAngle = angle?.value ?: 0f,
                sweepAngle = ARC,
                useCenter = false,
                topLeft = Offset(x = stroke / 2f, y = stroke / 2f),
                size = Size(width = this.size.width - stroke, height = this.size.height - stroke),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        },
    )
}
