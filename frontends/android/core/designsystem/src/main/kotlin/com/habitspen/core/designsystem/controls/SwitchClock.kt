package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.habitspen.core.designsystem.theme.HpTheme

/**
 * The clock of something that is on or off and moves differently each way. [on] changes in the same
 * instant as [progress] starts again, so no frame shows the new end before the movement.
 */
@Stable
internal class SwitchClock(initial: Boolean) {
    var on: Boolean by mutableStateOf(initial)
        private set

    private val clock = Animatable(1f)

    /** 1 at rest; below that it runs evenly from 0. */
    val progress: Float get() = clock.value

    suspend fun turn(to: Boolean, spec: FiniteAnimationSpec<Float>, moves: Boolean) {
        if (on == to) {
            clock.snapTo(1f)
            return
        }
        if (moves) clock.snapTo(0f)
        on = to
        clock.animateTo(targetValue = 1f, animationSpec = spec)
    }
}

/** A [SwitchClock] that follows [on]: [onMs] to switch on, [offMs] to switch off. It starts at rest. */
@Composable
internal fun rememberSwitchClock(on: Boolean, onMs: Int, offMs: Int): SwitchClock {
    val motion = HpTheme.motion
    val clock = remember { SwitchClock(on) }
    LaunchedEffect(on) {
        val spec = motion.motionTween<Float>(durationMs = if (on) onMs else offMs, easing = LinearEasing)
        clock.turn(to = on, spec = spec, moves = motion.isFull)
    }
    return clock
}

/** How far [ms] is between [from] and [to], eased. */
internal fun segment(ms: Float, from: Float, to: Float, easing: Easing): Float = when {
    ms <= from -> 0f
    ms >= to -> 1f
    else -> easing.transform((ms - from) / (to - from))
}
