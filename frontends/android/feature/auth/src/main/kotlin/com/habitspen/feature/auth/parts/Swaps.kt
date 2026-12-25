package com.habitspen.feature.auth.parts

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpTheme
import kotlin.math.roundToInt

private const val LEAVE_MS = 190
private const val APPEAR_MS = 420
private const val ARRIVE_MS = 560
private const val REDUCED_MS = 120
private const val OPEN_MS = 420
private const val CLOSE_MS = 300
private const val CLOSE_FADE_MS = 180

/** How far and how late a part moves when the page turns between logging in and signing up. */
internal class SwapStep(val dx: Dp, val delayMs: Int)

/**
 * The words of logging in giving way to the words of signing up and back (`_ModeSwap`): the old copy
 * leaves quickly to the side, the new one follows. With Reduce motion they only fade.
 */
@Composable
internal fun ModeSwap(
    signUp: Boolean,
    step: SwapStep,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.TopStart,
    content: @Composable (signUp: Boolean) -> Unit,
) {
    val motion = HpTheme.motion
    val across = with(LocalDensity.current) { step.dx.toPx() }.roundToInt()
    AnimatedContent(
        targetState = signUp,
        modifier = modifier,
        contentAlignment = alignment,
        transitionSpec = { swap(motion, toSignUp = targetState, across = across, delayMs = step.delayMs) },
        label = "ModeSwap",
    ) { content(it) }
}

private fun swap(motion: HpMotion, toSignUp: Boolean, across: Int, delayMs: Int): ContentTransform {
    val size = SizeTransform(clip = false) { _, _ -> motion.motionTween(OPEN_MS) }
    if (!motion.isFull) {
        return ContentTransform(fadeIn(motion.fade(REDUCED_MS)), fadeOut(motion.fade(REDUCED_MS)), sizeTransform = size)
    }
    val from = if (toSignUp) across else -across
    val enter = fadeIn(motion.motionTween(APPEAR_MS, delayMs = delayMs)) +
        slideInHorizontally(motion.motionTween(ARRIVE_MS, delayMs = delayMs)) { from }
    val exit = fadeOut(motion.motionTween(LEAVE_MS, HpEasing.EaseIn)) +
        slideOutHorizontally(motion.motionTween(LEAVE_MS, HpEasing.EaseIn)) { -from }
    return ContentTransform(enter, exit, sizeTransform = size)
}

/** A part only signing up has, or only the server's address: it opens the page as it appears. */
@Composable
internal fun Reveal(
    visible: Boolean,
    dy: Dp,
    delayMs: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val motion = HpTheme.motion
    val down = with(LocalDensity.current) { dy.toPx() }.roundToInt()
    val enter = if (motion.isFull) {
        fadeIn(motion.motionTween(OPEN_MS, delayMs = delayMs)) +
            slideInVertically(motion.motionTween(OPEN_MS, delayMs = delayMs)) { down } +
            expandVertically(motion.motionTween(OPEN_MS + delayMs))
    } else {
        fadeIn(motion.fade(REDUCED_MS))
    }
    val exit = if (motion.isFull) {
        fadeOut(motion.motionTween(CLOSE_FADE_MS, HpEasing.EaseIn)) + shrinkVertically(motion.motionTween(CLOSE_MS))
    } else {
        fadeOut(motion.fade(REDUCED_MS))
    }
    AnimatedVisibility(visible = visible, modifier = modifier, enter = enter, exit = exit) { content() }
}
