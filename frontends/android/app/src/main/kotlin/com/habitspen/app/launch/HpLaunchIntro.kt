package com.habitspen.app.launch

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.icons.HpBrandMark
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpBrandColors
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpFonts
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import kotlinx.coroutines.delay
import com.habitspen.core.designsystem.R as DesignR

/** Duration the intro holds Android's splash picture before settling (`hpLaunchIntroHold`, SH-01). */
public const val LAUNCH_HOLD_MS: Long = 260L

/** Splash mark size matching Android's 108 dp foreground scaled to 288 dp (`hpSplashMarkSize`). */
private val SPLASH_MARK_SIZE = (288f * 68.8f / 108f).dp
private val SETTLED_MARK_SIZE = 112.dp
private val MARK_LIFT = 30.dp
private val WORD_GAP = 18.dp
private val WORD_RISE = 10.dp
private const val WORD_SIZE = 30f
private const val WORD_LETTER_SPACING = -0.5f
private const val SETTLE_END = 0.52f
private const val WORD_START = 0.16f
private const val WORD_END = 0.54f
private const val CARD_GROWTH = 0.05f

internal const val LAUNCH_MARK_TAG = "launch-mark"
internal const val LAUNCH_WORDMARK_TAG = "launch-wordmark"

/** How far the part of the intro between [start] and [end] has come at [t], eased by [easing]. */
private fun part(t: Float, start: Float, end: Float, easing: Easing): Float =
    easing.transform(((t - start) / (end - start)).coerceIn(minimumValue = 0f, maximumValue = 1f))

/**
 * Cold-start launch intro matching `frontends/mobile/lib/ui/launch_intro.dart` (SH-01, stage-b.md §7):
 * - [MotionLevel.FULL]: 260 ms hold, then 780 ms: the logo settles from the splash picture's place
 *   and size (0-52%), the wordmark rises in under it (16-54%), the card fades out (52-100%) while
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
        if (!motion.isFull) onRevealProgress(1f)
        delay(LAUNCH_HOLD_MS)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = motion.launchFade(),
        ) {
            if (motion.isFull) {
                onRevealProgress(part(t = value, start = SETTLE_END, end = 1f, easing = HpEasing.EaseOutCubic))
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
                    part(t = t, start = SETTLE_END, end = 1f, easing = HpEasing.EaseInOutCubic)
                } else {
                    t
                }
                alpha = 1f - fadeOut
                val cardScale = if (isFullMotion) 1f + CARD_GROWTH * fadeOut else 1f
                scaleX = cardScale
                scaleY = cardScale
            }
            .background(HpColors.PureWhite),
        contentAlignment = Alignment.Center,
    ) {
        LaunchMark(progressProvider = if (isFullMotion) progressProvider else ({ 0f }))
        if (isFullMotion) LaunchWordmark(progressProvider = progressProvider)
    }
}

@Composable
private fun LaunchMark(progressProvider: () -> Float) {
    HpBrandMark(
        size = SPLASH_MARK_SIZE,
        modifier = Modifier
            .graphicsLayer {
                val settle = part(t = progressProvider(), start = 0f, end = SETTLE_END, easing = HpEasing.EaseOutCubic)
                val scale = 1f + (SETTLED_MARK_SIZE / SPLASH_MARK_SIZE - 1f) * settle
                scaleX = scale
                scaleY = scale
                translationY = -MARK_LIFT.toPx() * settle
            }
            .testTag(LAUNCH_MARK_TAG),
        tileColor = HpColors.PureWhite,
        accentColor = HpBrandColors.LaunchAccent,
    )
}

/** "Habits Pen" as `_cachedWordmark` draws it: always on white, so always black and orange. */
@Composable
private fun LaunchWordmark(progressProvider: () -> Float) {
    val firstWord = stringResource(DesignR.string.ds_brand_wordmark_first)
    val secondWord = stringResource(DesignR.string.ds_brand_wordmark_second)
    BasicText(
        text = buildAnnotatedString {
            append(firstWord)
            withStyle(SpanStyle(fontWeight = FontWeight.Light, color = HpBrandColors.LaunchAccent)) {
                append(secondWord)
            }
        },
        style = TextStyle(
            fontFamily = HpFonts.Outfit,
            fontSize = HpType.sp(WORD_SIZE),
            fontWeight = FontWeight.SemiBold,
            letterSpacing = WORD_LETTER_SPACING.sp,
            color = HpColors.ToastBackground,
        ),
        modifier = Modifier
            .graphicsLayer {
                val t = progressProvider()
                val word = part(t = t, start = WORD_START, end = WORD_END, easing = HpEasing.EaseOutCubic)
                alpha = word
                val settledY = SETTLED_MARK_SIZE / 2 - MARK_LIFT + WORD_GAP + (WORD_SIZE / 2).dp
                translationY = (settledY + WORD_RISE * (1f - word)).toPx()
            }
            .testTag(LAUNCH_WORDMARK_TAG),
    )
}

/**
 * Total launch intro duration in milliseconds for [motion] (used by `LaunchTest`).
 */
public fun launchIntroTotalMillis(motion: HpMotion): Long = when (motion.level) {
    MotionLevel.FULL -> LAUNCH_HOLD_MS + HpMotion.LAUNCH_SETTLE_MS
    MotionLevel.FADES -> LAUNCH_HOLD_MS + HpMotion.LAUNCH_FADE_MS
    MotionLevel.NONE -> 0L
}
