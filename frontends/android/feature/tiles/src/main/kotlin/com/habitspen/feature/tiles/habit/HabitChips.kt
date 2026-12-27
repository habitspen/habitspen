package com.habitspen.feature.tiles.habit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.model.Routine
import com.habitspen.core.ui.clockText
import com.habitspen.feature.tiles.R

private const val ON_CIRCLE_ALPHA = 0.22f

/** One choice of the Group section: "No group", a Group, or "New group" with its [icon]. */
// Reason: the chip's words, state, icon and action are one control.
@Suppress("LongParameterList")
@Composable
internal fun GroupChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: HpIconName? = null,
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R22)
    val ink = when {
        selected -> colors.reverseInk
        icon != null -> colors.muted
        else -> colors.ink
    }
    Row(
        modifier = modifier
            .semantics { this.selected = selected }
            .hpPress(onClick = onClick, pressedScale = 0.96f)
            .background(color = if (selected) colors.reverse else colors.card, shape = shape)
            .border(width = 1.dp, color = if (selected) Color.Transparent else colors.hairBorder, shape = shape)
            .wrapContentHeight()
            .defaultMinSize(minHeight = 44.dp)
            .hpInsideEdge(if (selected) 0.dp else 1.dp)
            .padding(start = if (selected || icon != null) 12.dp else 16.dp, end = 16.dp)
            .padding(vertical = HpSpace.XS),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (selected) HpIcon(icon = HpUiIcons.CHECK, size = 16.dp, tint = ink, accent = ink)
        if (!selected && icon != null) HpIcon(icon = icon, size = 16.dp, tint = ink)
        BasicText(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = ink).forName(label),
        )
    }
}

/** A Routine to join or leave, in its colour while joined, with its start time or "Any". */
@Composable
internal fun RoutineChip(routine: Routine, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val color = HabitColors.forPalette(routine.color.palette, colors.isDark).color
    val time = routine.time?.let { clockText(it.start) } ?: stringResource(R.string.tiles_any)
    val description = stringResource(R.string.tiles_routine_chip, routine.name, time)
    val shape = RoundedCornerShape(HpRadii.R22)
    val ink = if (selected) colors.switchKnob else colors.ink
    Row(
        modifier = modifier
            .hpPress(onClick = onClick, pressedScale = 0.96f)
            .background(color = if (selected) color else colors.card, shape = shape)
            .border(width = 1.dp, color = if (selected) Color.Transparent else colors.hairBorder, shape = shape)
            .clearAndSetSemantics {
                contentDescription = description
                toggleableState = ToggleableState(selected)
                onClick {
                    onClick()
                    true
                }
            }
            .wrapContentHeight()
            .defaultMinSize(minHeight = 44.dp)
            .padding(start = 10.dp, top = HpSpace.XS, end = 14.dp, bottom = HpSpace.XS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        JoinedMark(selected = selected, routine = routine)
        BasicText(
            text = routine.name,
            style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = ink),
            modifier = Modifier.padding(start = HpSpace.S, end = 6.dp),
        )
        BasicText(
            text = time,
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.SemiBold,
                color = if (selected) ink else colors.muted,
            ),
        )
    }
}

/** A plus until the Routine is joined, then a check, on a disc washed in the Routine's colour. */
@Composable
private fun JoinedMark(selected: Boolean, routine: Routine) {
    val colors = HpTheme.colors
    val look = HabitColors.forRoutine(routine.color, colors.isDark)
    val ink = if (selected) colors.switchKnob else look.color
    val disc = if (selected) colors.switchKnob.copy(alpha = ON_CIRCLE_ALPHA) else look.tint
    Box(
        modifier = Modifier.size(24.dp).background(color = disc, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(icon = if (selected) HpUiIcons.CHECK else HpUiIcons.PLUS, size = 12.dp, tint = ink, accent = ink)
    }
}
