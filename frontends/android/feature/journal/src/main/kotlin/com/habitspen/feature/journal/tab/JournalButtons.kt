package com.habitspen.feature.journal.tab

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpFloatingPen
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.feature.journal.R
import kotlinx.coroutines.launch

private const val APPEAR_MS = 200
private const val APPEARS_FROM = 0.86f
private const val PEN_PRESSED = 0.92f
private const val JUMP_PRESSED = 0.9f
private const val HALF_TURN = 180f
private val PEN = 56.dp
private val JUMP = 48.dp

/** The round button that writes a new entry. */
@Composable
internal fun PenButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val label = stringResource(R.string.journal_new_journal_entry)
    Box(
        modifier = modifier
            .semantics { contentDescription = label }
            .hpPress(onClick = onClick, pressedScale = PEN_PRESSED, minTapSize = PEN),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(PEN).hpFloatingPen(colors), contentAlignment = Alignment.Center) {
            HpIcon(icon = HpUiIcons.PEN, size = 24.dp, tint = colors.accent)
        }
    }
}

/** Jumps to the end the list was last moving to; its arrow turns with it. */
@Composable
internal fun ScrollButton(isShown: Boolean, jump: ScrollJump, modifier: Modifier = Modifier) {
    val motion = HpTheme.motion
    AnimatedVisibility(
        visible = isShown,
        modifier = modifier,
        enter = fadeIn(motion.fade(APPEAR_MS, HpEasing.EaseOutCubic)) +
            scaleIn(motion.slide(APPEAR_MS, HpEasing.EaseOutCubic), initialScale = APPEARS_FROM),
        exit = fadeOut(motion.fade(APPEAR_MS, HpEasing.EaseOutCubic)) +
            scaleOut(motion.slide(APPEAR_MS, HpEasing.EaseOutCubic), targetScale = APPEARS_FROM),
    ) {
        val scope = rememberCoroutineScope()
        val label = stringResource(if (jump.leadsUp) R.string.journal_scroll_top else R.string.journal_scroll_bottom)
        val turn = animateFloatAsState(
            targetValue = if (jump.leadsUp) HALF_TURN else 0f,
            animationSpec = motion.slide(APPEAR_MS),
            label = "JournalJumpArrow",
        )
        Box(
            modifier = Modifier
                .semantics { contentDescription = label }
                .hpPress(
                    onClick = { scope.launch { jump.go(motion) } },
                    pressedScale = JUMP_PRESSED,
                    haptic = HapticTick.LIGHT,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier.size(JUMP).hpFloatingPen(HpTheme.colors),
                contentAlignment = Alignment.Center,
            ) {
                HpIcon(
                    icon = HpUiIcons.DOWN,
                    modifier = Modifier.graphicsLayer { rotationZ = turn.value },
                    size = 20.dp,
                    tint = HpTheme.colors.ink,
                    strokeWidth = 2.2f,
                )
            }
        }
    }
}
