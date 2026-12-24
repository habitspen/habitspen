package com.habitspen.app.navigation

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.unveilIn
import androidx.compose.animation.veilOut
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpPageVeil
import kotlin.math.roundToInt

private const val IN_MS = 320
private const val BACK_MS = 280
private const val REDUCED_MS = 120

// Solid themes: the page below moves this share of the width aside.
private const val SOLID_BELOW = 0.22f

// Liquid Glass: how far a page comes from and the page below goes, and when each fades.
private const val GLASS_FROM = 0.18f
private const val GLASS_BELOW = 0.12f
private const val GLASS_IN_DELAY_MS = 48
private const val GLASS_IN_FADE_MS = 240
private const val GLASS_OUT_FADE_MS = 160
private const val GLASS_BACK_FADE_MS = 182
private const val GLASS_BACK_DELAY_MS = 42

/**
 * How a page comes over another and goes again (`_HpPageTransition` in Flutter's hp_theme.dart). In
 * the solid themes it slides over the whole width while the page below moves aside and darkens; over
 * Liquid Glass both move a little and cross-fade, as neither page hides the other. Reduce motion
 * leaves a short fade, and Remove animations nothing.
 */
internal fun pageForward(motion: HpMotion, isGlass: Boolean): ContentTransform = when {
    !motion.isFull -> still(motion)
    isGlass -> glassForward(motion)
    else -> solidForward(motion)
}

/** How the page on top leaves again, by its button or by the back gesture. */
internal fun pageBack(motion: HpMotion, isGlass: Boolean): ContentTransform = when {
    !motion.isFull -> still(motion)
    isGlass -> glassBack(motion)
    else -> solidBack(motion)
}

/** No movement: a fade under Reduce motion, nothing under Remove animations. */
private fun still(motion: HpMotion): ContentTransform = if (motion.isNone) {
    ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = null)
} else {
    ContentTransform(
        fadeIn(motion.fade(REDUCED_MS)),
        fadeOut(motion.fade(REDUCED_MS)),
        sizeTransform = null,
    )
}

// Reason: the veil over the page below is experimental in Compose animation, and is what Flutter draws.
@OptIn(ExperimentalAnimationApi::class)
private fun solidForward(motion: HpMotion): ContentTransform {
    val enter = slideInHorizontally(motion.motionTween(IN_MS, HpEasing.EaseOutCubic)) { it }
    val exit = slideOutHorizontally(motion.motionTween(IN_MS, HpEasing.EaseOutCubic)) { -share(it, SOLID_BELOW) } +
        veilOut(motion.motionTween(IN_MS, HpEasing.EaseOutCubic), targetColor = HpPageVeil)
    return ContentTransform(enter, exit, sizeTransform = null)
}

// Reason: the veil over the page below is experimental in Compose animation, and is what Flutter draws.
@OptIn(ExperimentalAnimationApi::class)
private fun solidBack(motion: HpMotion): ContentTransform {
    val enter = slideInHorizontally(motion.motionTween(BACK_MS, HpEasing.EaseOutCubic)) { -share(it, SOLID_BELOW) } +
        unveilIn(motion.motionTween(BACK_MS, HpEasing.EaseOutCubic), initialColor = HpPageVeil)
    val exit = slideOutHorizontally(motion.motionTween(BACK_MS, HpEasing.EaseOutCubic)) { it }
    return ContentTransform(enter, exit, sizeTransform = null)
}

private fun glassForward(motion: HpMotion): ContentTransform {
    val enter = slideInHorizontally(motion.motionTween(IN_MS, HpEasing.EaseOutCubic)) { share(it, GLASS_FROM) } +
        fadeIn(motion.motionTween(GLASS_IN_FADE_MS, HpEasing.FlutterEaseOut, delayMs = GLASS_IN_DELAY_MS))
    val exit = slideOutHorizontally(motion.motionTween(IN_MS, HpEasing.EaseOutCubic)) { -share(it, GLASS_BELOW) } +
        fadeOut(motion.motionTween(GLASS_OUT_FADE_MS, HpEasing.FlutterEaseOut))
    return ContentTransform(enter, exit, sizeTransform = null)
}

private fun glassBack(motion: HpMotion): ContentTransform {
    val enter = slideInHorizontally(motion.motionTween(BACK_MS, HpEasing.EaseOutCubic)) { -share(it, GLASS_BELOW) } +
        fadeIn(motion.motionTween(GLASS_BACK_FADE_MS, HpEasing.FlutterEaseOut, delayMs = GLASS_BACK_DELAY_MS))
    val exit = slideOutHorizontally(motion.motionTween(BACK_MS, HpEasing.EaseOutCubic)) { share(it, GLASS_FROM) } +
        fadeOut(motion.motionTween(GLASS_BACK_FADE_MS, HpEasing.FlutterEaseOut))
    return ContentTransform(enter, exit, sizeTransform = null)
}

private fun share(width: Int, part: Float): Int = (width * part).roundToInt()
