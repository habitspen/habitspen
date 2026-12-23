package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Dp
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val NUDGE_MS = 300
private const val NUDGE_PEAK = 0.4f
private const val TILT_MS = 420
private const val TILT_DEGREES = -3f
private const val TILT_SCALE = 0.96f

/** The small movements of a round button's icon (`_HpCircleButtonState`). */
@Stable
internal class CircleButtonMoves(private val scope: CoroutineScope, private val motion: HpMotion, distance: Dp) {
    private val nudged = Animatable(1f)
    private val tilted = Animatable(1f)
    private var wasActive: Boolean? = null

    /** Applied to the icon alone, while drawing. */
    val layer: GraphicsLayerScope.() -> Unit = {
        val v = nudged.value
        val share = if (v < NUDGE_PEAK) {
            EaseOut.transform(v / NUDGE_PEAK)
        } else {
            1f - EaseOut.transform((v - NUDGE_PEAK) / (1f - NUDGE_PEAK))
        }
        val upright = tilted.value
        translationX = distance.toPx() * share
        transformOrigin = TransformOrigin(pivotFractionX = 0.5f, pivotFractionY = 1f)
        rotationZ = TILT_DEGREES * (1f - upright)
        scaleX = TILT_SCALE + (1f - TILT_SCALE) * upright
        scaleY = scaleX
    }

    fun nudge() {
        if (!motion.isFull) return
        scope.launch {
            nudged.snapTo(0f)
            nudged.animateTo(targetValue = 1f, animationSpec = motion.motionTween(NUDGE_MS, easing = LinearEasing))
        }
    }

    suspend fun follow(active: Boolean) {
        val becameActive = active && wasActive == false
        wasActive = active
        if (!becameActive || !motion.isFull) return
        tilted.snapTo(0f)
        tilted.animateTo(targetValue = 1f, animationSpec = motion.motionTween(TILT_MS, easing = HpEasing.EaseTilt))
    }
}

@Composable
internal fun rememberCircleButtonMoves(active: Boolean, nudge: Dp): CircleButtonMoves {
    val scope = rememberCoroutineScope()
    val motion = HpTheme.motion
    val moves = remember(scope, motion, nudge) { CircleButtonMoves(scope = scope, motion = motion, distance = nudge) }
    LaunchedEffect(moves, active) { moves.follow(active) }
    return moves
}
