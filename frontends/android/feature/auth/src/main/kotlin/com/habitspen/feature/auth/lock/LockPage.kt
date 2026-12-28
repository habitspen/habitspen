package com.habitspen.feature.auth.lock

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.controls.hpSideInsets
import com.habitspen.core.designsystem.icons.HpBrandMark
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpBackdrop
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpShadow
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpShadows
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.security.LockProblem
import com.habitspen.feature.auth.R

private val SIDES = 32.dp
private val MARK = 76.dp
private val BUTTON = 96.dp
private val FINGER = 44.dp
private val EDGE = 2.5.dp
private const val FINGER_STROKE = 1.9f
private const val MESSAGE_FADE_MS = 220
private const val COME_IN_MS = 480
private const val COME_FROM = 0.72f
private const val PRESSED = 0.94f
private const val WAITING = 0.65f
private const val WAITING_FADE_MS = 180

// Free space, in parts: above the mark, above the button, below it.
private const val ABOVE = 3f
private const val BETWEEN = 2f

private val SHADOW_BLUR = 24.dp
private val SHADOW_SPREAD = (-6).dp
private val SHADOW_DROP = 12.dp
private const val SHADOW_ALPHA = 0.2f

/**
 * The page that covers a locked app (AC-06, stage-d.md §4.4). Its backdrop is opaque in every
 * theme, so that nothing below shows through; it scrolls when the screen is short or the text large.
 */
@Composable
internal fun LockPage(problem: LockProblem?, isAsking: Boolean, onUnlock: () -> Unit, modifier: Modifier = Modifier) {
    HpBackdrop(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            val screen = maxHeight
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    // As tall as the screen at least, so that the free space can be shared out.
                    .heightIn(min = screen)
                    .height(IntrinsicSize.Max)
                    .hpSideInsets()
                    .padding(horizontal = SIDES),
                verticalArrangement = Arrangement.Top,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.weight(ABOVE))
                Heading(problem = problem)
                Spacer(modifier = Modifier.weight(BETWEEN))
                FingerButton(isAsking = isAsking, onUnlock = onUnlock)
                BasicText(
                    text = stringResource(R.string.auth_lock_hint),
                    style = HpType.body(sizeSp = 15f, weight = FontWeight.SemiBold, color = HpTheme.colors.muted),
                    modifier = Modifier.padding(top = 16.dp),
                )
                Spacer(modifier = Modifier.weight(BETWEEN))
            }
        }
    }
}

@Composable
private fun Heading(problem: LockProblem?) {
    val motion = HpTheme.motion
    HpBrandMark(size = MARK)
    Spacer(modifier = Modifier.height(28.dp))
    HpPageTitle(
        title = stringResource(R.string.auth_lock_title),
        fontSizeSp = 34f,
        letterSpacingSp = -1f,
        textAlign = TextAlign.Center,
    )
    AnimatedContent(
        targetState = problem,
        transitionSpec = {
            fadeIn(motion.fade(MESSAGE_FADE_MS)) togetherWith fadeOut(motion.fade(MESSAGE_FADE_MS))
        },
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        contentAlignment = Alignment.TopCenter,
        label = "LockMessage",
    ) { shown ->
        val colors = HpTheme.colors
        BasicText(
            text = stringResource(shown?.text ?: R.string.auth_lock_line),
            // A failed try is read out by itself when it shows.
            modifier = Modifier.fillMaxWidth().semantics {
                if (shown != null) liveRegion = LiveRegionMode.Polite
            },
            style = HpType.body(
                sizeSp = 16f,
                weight = if (shown == null) FontWeight.Medium else FontWeight.SemiBold,
                color = if (shown == null) colors.muted else colors.destructive,
                lineHeightMultiple = 1.4f,
                textAlign = TextAlign.Center,
            ),
        )
    }
}

/** The button's shadow in the Light theme: a fifth of the ink. */
private fun lightShadow(ink: Color) = listOf(
    HpShadow(
        color = ink.copy(alpha = SHADOW_ALPHA),
        blur = SHADOW_BLUR,
        spread = SHADOW_SPREAD,
        offsetX = 0.dp,
        offsetY = SHADOW_DROP,
    ),
)

@Composable
private fun FingerButton(isAsking: Boolean, onUnlock: () -> Unit) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val spoken = stringResource(R.string.auth_lock_unlock)
    val size = remember { Animatable(if (motion.isFull) COME_FROM else 1f) }
    LaunchedEffect(Unit) { size.animateTo(targetValue = 1f, animationSpec = motion.spring(COME_IN_MS)) }
    val seen = animateFloatAsState(
        targetValue = if (isAsking) WAITING else 1f,
        animationSpec = motion.fade(WAITING_FADE_MS),
        label = "LockWaiting",
    )
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = size.value
                scaleY = size.value
                alpha = seen.value
            }
            .hpPress(onClick = onUnlock, enabled = !isAsking, pressedScale = PRESSED)
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .size(BUTTON)
            .hpShadows(
                shadows = if (colors.isDark) colors.raisedShadows else lightShadow(colors.ink),
                shape = CircleShape,
            )
            .hpTopHighlight(colors.raisedTopHighlight, BUTTON / 2)
            .background(color = if (colors.isDark) colors.raised else colors.reverse, shape = CircleShape)
            .border(width = EDGE, color = colors.accent, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(icon = HpUiIcons.FINGER, size = FINGER, tint = colors.accent, strokeWidth = FINGER_STROKE)
    }
}
