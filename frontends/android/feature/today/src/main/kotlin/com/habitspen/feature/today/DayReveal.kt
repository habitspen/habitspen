package com.habitspen.feature.today

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpTheme
import java.time.LocalDate

private const val REVEAL_MS = 240

/** What a part of the screen showed, to know whether another day changes it. */
private class RevealMemory(var day: LocalDate, var look: Any) {
    var clock = Animatable(1f)

    fun next(nextDay: LocalDate, nextLook: Any, moves: Boolean): Animatable<Float, *> {
        if (nextDay != day && nextLook != look) clock = Animatable(if (moves) 0f else 1f)
        day = nextDay
        look = nextLook
        return clock
    }
}

/**
 * A part of Today that comes in softly when another [day] makes it look different (`HpRevealIn`).
 * [look] is what decides that; a part that stays the same doesn't blink.
 */
@Composable
internal fun DayReveal(day: LocalDate, look: Any, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val motion = HpTheme.motion
    val memory = remember { RevealMemory(day = day, look = look) }
    val clock = remember(
        key1 = day,
        key2 = look,
    ) { memory.next(nextDay = day, nextLook = look, moves = !motion.isNone) }
    LaunchedEffect(clock) {
        clock.animateTo(
            targetValue = 1f,
            animationSpec = motion.fade(durationMs = REVEAL_MS, easing = HpEasing.EaseOutCubic),
        )
    }
    Box(
        modifier = modifier.graphicsLayer {
            alpha = clock.value
            translationY = if (motion.isFull) 10.dp.toPx() * (1f - clock.value) else 0f
        },
    ) { content() }
}
