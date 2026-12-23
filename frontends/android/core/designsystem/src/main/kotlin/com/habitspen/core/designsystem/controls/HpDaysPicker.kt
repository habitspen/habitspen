package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.WeekdayMask
import java.time.DayOfWeek

private val DAY_CIRCLE = 44.dp

/**
 * The three presets above seven day circles (`HpDaysPicker` in `hp_controls.dart`, stage-b.md §5).
 * Every day may be switched off; the editor says what that means. Each circle announces
 * `"Monday, on"` / `"Monday, off"` to TalkBack.
 */
// Reason: FlowRow wraps the three schedule preset chips cleanly at 2× font scale on narrow phones.
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun HpDaysPicker(
    mask: WeekdayMask,
    onChange: (WeekdayMask) -> Unit,
    modifier: Modifier = Modifier,
    selectedColor: Color = HpTheme.colors.accent,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.M)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(HpSpace.S)) {
            PresetChip(
                label = stringResource(R.string.ds_days_every_day),
                selected = mask == WeekdayMask.EVERY_DAY,
                onClick = { onChange(WeekdayMask.EVERY_DAY) },
            )
            PresetChip(
                label = stringResource(R.string.ds_days_weekdays),
                selected = mask == WeekdayMask.WEEKDAYS,
                onClick = { onChange(WeekdayMask.WEEKDAYS) },
            )
            PresetChip(
                label = stringResource(R.string.ds_days_weekends),
                selected = mask == WeekdayMask.WEEKENDS,
                onClick = { onChange(WeekdayMask.WEEKENDS) },
            )
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            for (day in DayOfWeek.entries) {
                DayToggle(
                    day = day,
                    active = day in mask,
                    selectedColor = selectedColor,
                    onClick = { onChange(WeekdayMask(mask.bits xor (1 shl day.ordinal))) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DayToggle(
    day: DayOfWeek,
    active: Boolean,
    selectedColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val fullName = stringResource(weekdayFullNameRes(day))
    val shortLabel = stringResource(weekdayShortNameRes(day))
    val description = stringResource(if (active) R.string.ds_day_state_on else R.string.ds_day_state_off, fullName)
    Box(
        modifier = modifier
            .semantics {
                contentDescription = description
                selected = active
                role = Role.Checkbox
            }
            .hpPress(onClick = onClick, pressedScale = 0.94f, haptic = HapticTick.LIGHT, role = Role.Checkbox),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(DAY_CIRCLE)
                .background(color = if (active) selectedColor else colors.card, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = shortLabel,
                style = HpType.body(
                    weight = FontWeight.Bold,
                    color = if (active) colors.switchKnob else colors.muted,
                ),
            )
        }
    }
}

@Composable
private fun PresetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = HpTheme.colors
    Box(
        modifier = Modifier
            .semantics { this.selected = selected }
            .hpPress(onClick = onClick, haptic = HapticTick.LIGHT),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = 40.dp)
                .background(
                    color = if (selected) colors.reverse else colors.card,
                    shape = RoundedCornerShape(HpRadii.R20),
                )
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = label,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.Bold,
                    color = if (selected) colors.reverseInk else colors.ink,
                ),
            )
        }
    }
}

private fun weekdayFullNameRes(day: DayOfWeek): Int = when (day) {
    DayOfWeek.MONDAY -> R.string.ds_weekday_mon
    DayOfWeek.TUESDAY -> R.string.ds_weekday_tue
    DayOfWeek.WEDNESDAY -> R.string.ds_weekday_wed
    DayOfWeek.THURSDAY -> R.string.ds_weekday_thu
    DayOfWeek.FRIDAY -> R.string.ds_weekday_fri
    DayOfWeek.SATURDAY -> R.string.ds_weekday_sat
    DayOfWeek.SUNDAY -> R.string.ds_weekday_sun
}

private fun weekdayShortNameRes(day: DayOfWeek): Int = when (day) {
    DayOfWeek.MONDAY -> R.string.ds_weekday_short_mon
    DayOfWeek.TUESDAY -> R.string.ds_weekday_short_tue
    DayOfWeek.WEDNESDAY -> R.string.ds_weekday_short_wed
    DayOfWeek.THURSDAY -> R.string.ds_weekday_short_thu
    DayOfWeek.FRIDAY -> R.string.ds_weekday_short_fri
    DayOfWeek.SATURDAY -> R.string.ds_weekday_short_sat
    DayOfWeek.SUNDAY -> R.string.ds_weekday_short_sun
}
