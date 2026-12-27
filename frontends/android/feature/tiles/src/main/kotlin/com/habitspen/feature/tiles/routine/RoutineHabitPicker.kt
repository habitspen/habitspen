package com.habitspen.feature.tiles.routine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.controls.HpFieldHeader
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.resolveHabitIcon
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.model.Habit
import com.habitspen.feature.tiles.R

private const val NAME_SIZE = 15f
private const val NAME_LINE = 1.15f

private const val ON_BOX_ALPHA = 0.22f

/** Which active habits belong to the Routine, two to a row, one with very large text. */
@Composable
internal fun RoutineHabitPicker(
    habits: List<Habit>,
    picked: List<String>,
    ringing: Boolean,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = habits.count { it.id.value in picked }
    val columns = if (LocalDensity.current.fontScale > LARGE_TEXT_SCALE) 1 else 2
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HpFieldHeader(
            title = stringResource(R.string.tiles_habits),
            trailing = pluralStringResource(id = R.plurals.tiles_picked, count = count, count),
            trailingMuted = count == 0,
        )
        for (row in habits.chunked(columns)) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (habit in row) {
                    HabitPickTile(
                        habit = habit,
                        selected = habit.id.value in picked,
                        onClick = { onToggle(habit.id.value) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                if (row.size < columns) Spacer(modifier = Modifier.weight(1f))
            }
        }
        PickerHint(noHabits = habits.isEmpty(), needsOne = ringing && count == 0)
    }
}

/** Why the Routine would have nothing to ring for. */
@Composable
private fun PickerHint(noHabits: Boolean, needsOne: Boolean) {
    val hint = when {
        noHabits -> stringResource(R.string.tiles_no_habits_add)
        needsOne -> stringResource(R.string.tiles_pick_to_ring)
        else -> return
    }
    BasicText(
        text = hint,
        style = HpType.body(
            sizeSp = 14f,
            weight = FontWeight.Medium,
            color = HpTheme.colors.muted,
            lineHeightMultiple = 1.4f,
        ),
        modifier = Modifier.padding(horizontal = HpSpace.XS),
    )
}

@Composable
private fun HabitPickTile(habit: Habit, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val habitColor = HabitColors.forPalette(habit.color.palette, colors.isDark)
    val shape = RoundedCornerShape(HpRadii.R20)
    val nameLines = with(LocalDensity.current) { NAME_SIZE.sp.toDp() } * NAME_LINE * 2
    Row(
        modifier = modifier
            .hpPress(onClick = onClick, pressedScale = 0.96f)
            .background(color = if (selected) habitColor.color else colors.card, shape = shape)
            .border(width = 1.dp, color = if (selected) Color.Transparent else colors.hairBorder, shape = shape)
            .clearAndSetSemantics {
                contentDescription = habit.name
                toggleableState = ToggleableState(selected)
                onClick {
                    onClick()
                    true
                }
            }
            // Room for two lines of the name at the person's text size.
            .heightIn(min = maxOf(a = 64.dp, b = nameLines + 20.dp))
            .padding(start = 10.dp, top = HpSpace.S, end = HpSpace.M, bottom = HpSpace.S),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    color = if (selected) colors.switchKnob.copy(alpha = ON_BOX_ALPHA) else habitColor.tint,
                    shape = RoundedCornerShape(14.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(
                icon = resolveHabitIcon(icon = habit.icon, kind = habit.kind, color = habit.color),
                size = 20.dp,
                tint = if (selected) colors.switchKnob else habitColor.color,
            )
        }
        BasicText(
            text = habit.name,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(
                sizeSp = NAME_SIZE,
                weight = FontWeight.Bold,
                color = if (selected) colors.switchKnob else colors.ink,
                lineHeightMultiple = NAME_LINE,
            ).forName(habit.name),
        )
    }
}
