package com.habitspen.feature.settings.notifications

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.domain.routine.MAX_REMINDERS
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.TonalPill

private const val CHANGE_MS = 260
private const val MESSAGE_ALPHA = 0.78f

/** What the card's buttons do. */
internal class ReminderActions(val onAllow: () -> Unit, val onSettings: () -> Unit, val onOnTime: () -> Unit)

/** Whether reminders come through, and what to do if they don't (`_RemindersCard`). */
@Composable
internal fun ReminderStatusCard(state: NotificationsUiState, actions: ReminderActions, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val isOff = state.card == ReminderCard.OFF
    val shape = RoundedCornerShape(HpRadii.R24)
    val change = HpTheme.motion.motionTween<Color>(CHANGE_MS)
    val fill by animateColorAsState(if (isOff) colors.reverse else colors.card, change, label = "ReminderCard")
    val edge by animateColorAsState(
        targetValue = when {
            !isOff -> colors.hairBorder
            colors.isGlass -> colors.raisedBorder
            else -> Color.Transparent
        },
        animationSpec = change,
        label = "ReminderCardEdge",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(color = fill, shape = shape)
            .border(width = 1.dp, color = edge, shape = shape)
            .hpTopHighlight(if (isOff) colors.raisedTopHighlight else colors.hairTopHighlight, HpRadii.R24)
            .hpInsideEdge()
            .padding(HpSpace.L),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(HpSpace.M)) {
            StatusIcon(card = state.card)
            StatusWords(state = state, modifier = Modifier.weight(1f).padding(top = 1.dp))
        }
        StatusButtons(state = state, actions = actions)
    }
}

@Composable
private fun StatusIcon(card: ReminderCard) {
    val colors = HpTheme.colors
    val isOff = card == ReminderCard.OFF
    val icon: HpIconName
    val tint: Color
    when (card) {
        ReminderCard.CHECKING -> {
            icon = HpUiIcons.REFRESH
            tint = colors.muted
        }

        ReminderCard.OFF -> {
            icon = HpUiIcons.BELL_OFF
            tint = colors.accent
        }

        ReminderCard.LATE -> {
            icon = HpUiIcons.CLOCK
            tint = colors.accentText
        }

        ReminderCard.ON -> {
            icon = HpUiIcons.BELL
            tint = colors.good
        }
    }
    val onReverse = if (colors.isDark) colors.background else HpColors.OnReverse
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(color = if (isOff) onReverse else colors.raised, shape = CircleShape)
            .border(width = 1.dp, color = if (isOff) Color.Transparent else colors.hairBorder, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(icon = icon, size = 20.dp, tint = tint)
    }
}

@Composable
private fun StatusWords(state: NotificationsUiState, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val isOff = state.card == ReminderCard.OFF
    val (title, message) = when (state.card) {
        ReminderCard.CHECKING -> R.string.settings_rings_checking to R.string.settings_rings_checking_line
        ReminderCard.OFF -> R.string.settings_rings_off to R.string.settings_rings_off_line
        ReminderCard.LATE -> R.string.settings_rings_late to R.string.settings_rings_late_line
        ReminderCard.ON -> R.string.settings_rings_on to R.string.settings_rings_on_line
    }
    Column(modifier = modifier) {
        BasicText(
            text = stringResource(title),
            style = HpType.body(
                sizeSp = 16f,
                weight = FontWeight.Bold,
                color = if (isOff) colors.reverseInk else colors.ink,
            ),
        )
        BasicText(
            text = stringResource(message),
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.Medium,
                color = if (isOff) colors.reverseInk.copy(alpha = MESSAGE_ALPHA) else colors.muted,
                lineHeightMultiple = 1.4f,
            ),
            modifier = Modifier.padding(top = 3.dp),
        )
        if (state.skipped > 0 && state.card != ReminderCard.CHECKING) {
            BasicText(
                text = stringResource(R.string.settings_rings_skipped, MAX_REMINDERS, state.skipped),
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.SemiBold,
                    color = if (isOff) colors.accent else colors.accentText,
                    lineHeightMultiple = 1.4f,
                ),
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun StatusButtons(state: NotificationsUiState, actions: ReminderActions) {
    when (state.card) {
        ReminderCard.CHECKING, ReminderCard.ON -> Unit

        ReminderCard.LATE -> TonalPill(
            label = stringResource(R.string.settings_allow_on_time),
            onClick = actions.onOnTime,
            modifier = Modifier.padding(top = 14.dp),
        )

        ReminderCard.OFF -> {
            TonalPill(
                label = stringResource(R.string.settings_allow_notifications),
                onClick = actions.onAllow,
                modifier = Modifier.padding(top = 14.dp),
            )
            if (state.canOpenSettings) {
                TonalPill(
                    label = stringResource(R.string.settings_open_system),
                    onClick = actions.onSettings,
                    modifier = Modifier.padding(top = HpSpace.S),
                )
            }
        }
    }
}
