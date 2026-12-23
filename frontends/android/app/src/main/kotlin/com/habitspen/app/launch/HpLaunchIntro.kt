package com.habitspen.app.launch

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpBrandLockup
import com.habitspen.core.designsystem.icons.HpBrandMark
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpBrandColors
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import kotlinx.coroutines.delay

/** Duration the intro holds Android's splash picture before settling (`hpLaunchIntroHold`, SH-01). */
public const val LAUNCH_HOLD_MS: Long = 260L

/** Splash mark size matching Android's 108 dp foreground scaled to 288 dp (`hpSplashMarkSize`). */
private val SPLASH_MARK_SIZE = (288f * 68.8f / 108f).dp
private const val SETTLE_SPLIT = 0.52f
private const val WORD_START = 0.16f
private const val WORD_SPAN = 0.38f
private const val WORDMARK_RISE_PX = 18f

/**
 * Cold-start launch intro matching `frontends/mobile/lib/ui/launch_intro.dart` (SH-01, stage-b.md §7):
 * - [MotionLevel.FULL]: 260 ms hold + 780 ms logo settle, wordmark slide-in, and fade-out while
 *   reporting [onRevealProgress] (`0f..1f`) so the underlying Home scales smoothly `0.985 -> 1.0`.
 * - [MotionLevel.FADES]: 260 ms hold + 200 ms fade-out with no scaling.
 * - [MotionLevel.NONE]: finishes immediately (0 ms).
 */
@Composable
public fun HpLaunchIntro(onDone: () -> Unit, modifier: Modifier = Modifier, onRevealProgress: (Float) -> Unit = {}) {
    val motion = HpTheme.motion
    val progress = remember { Animatable(0f) }

    LaunchedEffect(motion.level) {
        if (motion.isNone) {
            onRevealProgress(1f)
            onDone()
            return@LaunchedEffect
        }
        delay(LAUNCH_HOLD_MS)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = motion.launchFade(),
        ) {
            if (motion.isFull) {
                val reveal = ((value - SETTLE_SPLIT) / (1f - SETTLE_SPLIT)).coerceIn(
                    minimumValue = 0f,
                    maximumValue = 1f,
                )
                onRevealProgress(reveal)
            }
        }
        onRevealProgress(1f)
        onDone()
    }

    if (motion.isNone) return

    LaunchIntroOverlay(
        isFullMotion = motion.isFull,
        progressProvider = { progress.value },
        modifier = modifier,
    )
}

@Composable
private fun LaunchIntroOverlay(isFullMotion: Boolean, progressProvider: () -> Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val t = progressProvider()
                val fadeOut = if (isFullMotion) {
                    ((t - SETTLE_SPLIT) / (1f - SETTLE_SPLIT)).coerceIn(minimumValue = 0f, maximumValue = 1f)
                } else {
                    t
                }
                alpha = 1f - fadeOut
                val cardScale = if (isFullMotion) 1f + 0.05f * fadeOut else 1f
                scaleX = cardScale
                scaleY = cardScale
            }
            .background(HpColors.PureWhite),
        contentAlignment = Alignment.Center,
    ) {
        if (isFullMotion) {
            LaunchSettleContent(progressProvider = progressProvider)
        } else {
            HpBrandMark(
                size = SPLASH_MARK_SIZE,
                tileColor = HpColors.PureWhite,
                accentColor = HpBrandColors.LaunchAccent,
            )
        }
    }
}

@Composable
private fun LaunchSettleContent(progressProvider: () -> Float) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                val settle = (progressProvider() / SETTLE_SPLIT).coerceIn(minimumValue = 0f, maximumValue = 1f)
                val eased = HpEasing.EaseOut.transform(settle)
                val scale = 1f - 0.52f * eased
                scaleX = scale
                scaleY = scale
            },
        ) {
            HpBrandMark(
                size = SPLASH_MARK_SIZE,
                tileColor = HpColors.PureWhite,
                accentColor = HpBrandColors.LaunchAccent,
            )
        }
        Box(
            modifier = Modifier.graphicsLayer {
                val word = ((progressProvider() - WORD_START) / WORD_SPAN).coerceIn(
                    minimumValue = 0f,
                    maximumValue = 1f,
                )
                val eased = HpEasing.EaseOut.transform(word)
                alpha = eased
                translationY = (1f - eased) * WORDMARK_RISE_PX
            },
        ) {
            HpBrandLockup(markSize = 0.dp, fontSizeSp = 28f, gap = 0.dp)
        }
    }
}

/**
 * Total launch intro duration in milliseconds for [motion] (used by `LaunchTest`).
 */
public fun launchIntroTotalMillis(motion: HpMotion): Long = when (motion.level) {
    MotionLevel.FULL -> LAUNCH_HOLD_MS + HpMotion.LAUNCH_SETTLE_MS
    MotionLevel.FADES -> LAUNCH_HOLD_MS + HpMotion.LAUNCH_FADE_MS
    MotionLevel.NONE -> 0L
}
