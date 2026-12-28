package com.habitspen.feature.today.routines

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpRollingNumber
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.RoutineCardColors
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.ui.startsInText
import com.habitspen.feature.today.R
import com.habitspen.feature.today.RoutineCard
import com.habitspen.feature.today.RoutineStatus

private const val HEADER_PRESSED = 0.985f
private const val GROUND_FADE_MS = 280
private const val WORD_FADE_MS = 180
private const val ARROW_MS = 320
private const val HALF_TURN = 180f
private val CARD_RADIUS = 24.dp

/** The colours of a card: its own, and the quiet text on it. */
@Immutable
internal data class CardInk(val own: Color, val muted: Color)

@Composable
internal fun statusText(status: RoutineStatus): String = when (status) {
    RoutineStatus.NoHabits -> stringResource(R.string.today_routine_no_habits)
    RoutineStatus.Later -> stringResource(R.string.today_routine_later)
    RoutineStatus.Done -> stringResource(R.string.today_routine_done)
    is RoutineStatus.Left -> pluralStringResource(id = R.plurals.today_routine_left, count = status.count, status.count)
    is RoutineStatus.StartsIn -> startsInText(status.minutes)
}

/**
 * One Routine on Today (`_RoutineSnapCard`): its name and what is left, its time, how many habits
 * are done, and once opened the habits themselves to tick.
 */
@Composable
internal fun RoutineCardView(
    card: RoutineCard,
    isActive: Boolean,
    isOpen: Boolean,
    isFuture: Boolean,
    actions: CarouselActions,
    onToggle: () -> Unit,
) {
    val colors = HpTheme.colors
    val own = HabitColors.forRoutine(color = card.color, isDark = colors.isDark).color
    val ink = CardInk(own = own, muted = RoutineCardColors.muted(theme = colors, done = card.allDone))
    val ground by animateColorAsState(
        targetValue = RoutineCardColors.ground(color = own, theme = colors, done = card.allDone),
        animationSpec = HpTheme.motion.fade(GROUND_FADE_MS),
        label = "card ground",
    )
    val shape = RoundedCornerShape(CARD_RADIUS)
    val edge = when {
        card.featured -> own
        card.allDone -> own.copy(alpha = if (colors.isDark) 0.34f else 0.28f)
        else -> colors.hairBorder
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 164.dp)
            // Before the edge, so that the line lies over it, the featured card's coloured one too.
            .hpTopHighlight(color = colors.hairTopHighlight, cornerRadius = CARD_RADIUS)
            .background(color = ground, shape = shape)
            .border(width = if (card.featured) 2.dp else 1.dp, color = edge, shape = shape)
            // Flutter's border takes its own room inside the card.
            .padding(if (card.featured) 18.dp else 17.dp),
    ) {
        val spoken = headerSpoken(card = card, isOpen = isOpen)
        Column(
            modifier = Modifier
                .semantics { contentDescription = spoken }
                .hpPress(onClick = onToggle, pressedScale = HEADER_PRESSED, haptic = null),
        ) {
            CardTitle(
                card = card,
                ink = ink,
                onEdit = if (isActive) ({ actions.onEdit(card.id) }) else null,
            )
            CardTime(time = card.time, muted = ink.muted, modifier = Modifier.padding(top = 14.dp))
            CardFooter(
                card = card,
                isOpen = isOpen,
                muted = ink.muted,
                modifier = Modifier.padding(top = 18.dp),
            )
        }
        CardRows(rows = card.rows, isOpen = isOpen, isFuture = isFuture, onTick = actions.onTick)
    }
}

@Composable
private fun headerSpoken(card: RoutineCard, isOpen: Boolean): String {
    val said = stringResource(
        R.string.today_routine_cd,
        card.name,
        statusText(card.status),
        card.finished.toString(),
        card.total.toString(),
    )
    return when {
        card.rows.isEmpty() -> said
        isOpen -> stringResource(R.string.today_routine_closes_cd, said)
        else -> stringResource(R.string.today_routine_opens_cd, said)
    }
}

@Composable
@ReadOnlyComposable
private fun footerStyle(muted: Color): TextStyle = HpType.body(
    sizeSp = 14f,
    weight = FontWeight.Medium,
    color = muted,
    lineHeightMultiple = HpType.INHERITED_LINE,
)

@Composable
private fun CardFooter(card: RoutineCard, isOpen: Boolean, muted: Color, modifier: Modifier) {
    val style = footerStyle(muted)
    FlowRow(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics {},
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (card.total == 0) {
            BasicText(
                text = stringResource(R.string.today_routine_none_due),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = style,
            )
            return@FlowRow
        }
        HpRollingNumber(
            value = card.finished,
            modifier = Modifier.padding(end = 8.dp),
            style = style,
            color = muted,
            suffix = pluralStringResource(id = R.plurals.today_routine_count, count = card.total, card.total),
        )
        OpenWord(isOpen = isOpen, muted = muted)
    }
}

/** *Tap to open* or *Close*, with an arrow that turns over. */
@Composable
private fun OpenWord(isOpen: Boolean, muted: Color) {
    val motion = HpTheme.motion
    val turn = animateFloatAsState(
        targetValue = if (isOpen) HALF_TURN else 0f,
        animationSpec = motion.slide(ARROW_MS),
        label = "arrow",
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Crossfade(targetState = isOpen, animationSpec = motion.fade(WORD_FADE_MS), label = "open word") { open ->
            BasicText(
                text = stringResource(if (open) R.string.today_routine_close else R.string.today_routine_open),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = footerStyle(muted),
            )
        }
        Box(modifier = Modifier.graphicsLayer { rotationZ = turn.value }) {
            HpIcon(icon = HpUiIcons.DOWN, size = 18.dp, tint = muted, strokeWidth = 2f)
        }
    }
}
