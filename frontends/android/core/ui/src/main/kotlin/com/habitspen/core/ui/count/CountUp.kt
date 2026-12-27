package com.habitspen.core.ui.count

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpTheme
import kotlin.math.abs
import kotlin.math.roundToInt

private const val SMALL_STEP = 10
private const val SMALL_BASE_MS = 70
private const val SMALL_MS_EACH = 12
private const val BIG_BASE_MS = 320
private const val BIG_EXTRA_MOST_MS = 280
private const val BIG_MS_EACH = 0.42f

/**
 * A number that counts up to [count] and on from where it is when [count] grows again
 * (`HpAnimatedCountText`). It counts from nothing, but never shows 0 for a number that is more;
 * with no motion it is [count] at once.
 */
@Composable
public fun rememberCountUp(count: Int): State<Int> {
    val motion = HpTheme.motion
    val shown = remember { Animatable(0f) }
    LaunchedEffect(count, motion) {
        val step = abs(count - shown.value.roundToInt())
        val ms = if (step <= SMALL_STEP) {
            SMALL_BASE_MS + step * SMALL_MS_EACH
        } else {
            BIG_BASE_MS + minOf(a = BIG_EXTRA_MOST_MS, b = (step * BIG_MS_EACH).toInt())
        }
        shown.animateTo(count.toFloat(), motion.motionTween(ms, HpEasing.EaseOutCubic))
    }
    val least = minOf(a = count, b = 1)
    // Rounded as in today's app: cut off, the last number would only come with the very end.
    return remember(least) { derivedStateOf { shown.value.roundToInt().coerceAtLeast(least) } }
}
