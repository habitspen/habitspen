package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import kotlin.math.PI
import kotlin.math.sin

private const val ROUND_MS = 600
private const val BARS = 3
private const val LAG = 0.33f
private const val LEAST = 0.35f
private const val MIDDLE_AT_REST = 0.5f
private const val SIDE_AT_REST = 0.2f
private val BAR_WIDTH = 3.dp
private val BAR_GAP = 2.5.dp
private val BAR_CORNER = 2.dp
private val HEIGHT = 16.dp
private val WIDTH = BAR_WIDTH * BARS + BAR_GAP * (BARS - 1)

/**
 * Three bars that move while a sound plays (`HpEqualizer` in `hp_controls.dart`). With less motion
 * they stand still. They move while drawing, so nothing recomposes.
 */
@Composable
public fun HpEqualizer(color: Color, modifier: Modifier = Modifier) {
    val motion = HpTheme.motion
    val round = if (motion.isFull) {
        rememberInfiniteTransition(label = "HpEqualizer").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = motion.turning(ROUND_MS),
            label = "HpEqualizerRound",
        )
    } else {
        null
    }
    Spacer(
        modifier = modifier.size(width = WIDTH, height = HEIGHT).drawBehind {
            repeat(BARS) { bar ->
                val phase = round?.let { (it.value + bar * LAG) % 1f }
                    ?: if (bar == 1) MIDDLE_AT_REST else SIDE_AT_REST
                val share = LEAST + (1f - LEAST) * sin(phase * PI.toFloat())
                val height = size.height * share
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x = (BAR_WIDTH + BAR_GAP).toPx() * bar, y = (size.height - height) / 2f),
                    size = Size(width = BAR_WIDTH.toPx(), height = height),
                    cornerRadius = CornerRadius(BAR_CORNER.toPx()),
                )
            }
        },
    )
}
