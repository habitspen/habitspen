package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.WeekdayMask
import java.time.DayOfWeek

/**
 * Seven-day schedule picker with presets (`HpDaysPicker` in `hp_controls.dart`, stage-b.md §5).
 * Each day pill announces `"Monday, on"` / `"Monday, off"` to TalkBack.
 */
// Reason: FlowRow wraps the three schedule preset chips cleanly at 2× font scale on narrow phones.
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun HpDaysPicker(mask: WeekdayMask, onChange: (WeekdayMask) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.S)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (day in DayOfWeek.entries) {
                val active = day in mask
                DayTogglePill(
                    day = day,
                    active = active,
                    onClick = {
                        val toggled = WeekdayMask(mask.bits xor (1 shl day.ordinal))
                        if (toggled != WeekdayMask.NONE) onChange(toggled)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
            verticalArrangement = Arrangement.spacedBy(HpSpace.S),
        ) {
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
    }
}

@Composable
private fun DayTogglePill(day: DayOfWeek, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val fullName = stringResource(weekdayFullNameRes(day))
    val shortLabel = stringResource(weekdayShortNameRes(day))
    val cd = stringResource(if (active) R.string.ds_day_state_on else R.string.ds_day_state_off, fullName)
    val shape = RoundedCornerShape(HpRadii.R14)
    val bgModifier = if (active) {
        Modifier.background(color = colors.accent, shape = shape)
    } else {
        Modifier.hpSurface(colors = colors, cornerRadius = HpRadii.R14)
    }
    Box(
        modifier = modifier
            .semantics {
                contentDescription = cd
                selected = active
                role = Role.Checkbox
            }
            .hpPress(onClick = onClick, haptic = HapticTick.LIGHT, role = Role.Checkbox)
            .then(bgModifier)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = shortLabel,
            style = HpType.label().copy(color = if (active) colors.callToActionForeground else colors.muted),
        )
    }
}

@Composable
private fun PresetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.FULL)
    val bg = if (selected) {
        Modifier
            .background(color = colors.tint, shape = shape)
            .border(width = 1.dp, color = colors.accent, shape = shape)
    } else {
        Modifier.hpSurface(colors = colors, cornerRadius = HpRadii.FULL)
    }
    Box(
        modifier = Modifier
            .semantics { this.selected = selected }
            .hpPress(onClick = onClick, haptic = HapticTick.LIGHT, minTapSize = 40.dp)
            .then(bg)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = HpType.caption().copy(color = if (selected) colors.accentText else colors.muted),
        )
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
