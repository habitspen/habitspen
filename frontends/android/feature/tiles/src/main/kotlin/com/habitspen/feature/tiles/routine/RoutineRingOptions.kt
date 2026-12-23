package com.habitspen.feature.tiles.routine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpDaysPicker
import com.habitspen.core.designsystem.controls.HpFormSection
import com.habitspen.core.designsystem.controls.HpMoreOptions
import com.habitspen.core.designsystem.controls.HpTimeStepper
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.ui.alertText
import com.habitspen.core.ui.clockText
import com.habitspen.core.ui.durationText
import com.habitspen.core.ui.ringDaysText
import com.habitspen.core.ui.soundHint
import com.habitspen.core.ui.soundName
import com.habitspen.core.ui.vibrationHint
import com.habitspen.core.ui.vibrationName
import com.habitspen.feature.tiles.R
import com.habitspen.feature.tiles.editor.SwitchCard
import java.time.LocalTime

private const val MINUTES_PER_HOUR = 60

/** A vibration's picture: bar widths in order, negative for a pause (`hpRoutineVibes`). */
// Reason: the widths are the pictures themselves, one list each; names would say no more.
@Suppress("MagicNumber")
private fun bars(vibration: RoutineVibration): List<Int> = when (vibration) {
    RoutineVibration.NONE -> emptyList()
    RoutineVibration.HEARTBEAT -> listOf(14, -8, 28)
    RoutineVibration.PULSE -> listOf(16, -10, 16, -10, 16)
    RoutineVibration.LONG_WAVE -> listOf(72)
    RoutineVibration.RAPID -> listOf(8, -6, 8, -6, 8, -6, 8)
}

/** End time, ring days, sound and vibration, folded under "More options". */
@Composable
internal fun RoutineRingOptions(
    draft: RoutineDraft,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEdit: (RoutineDraft.() -> RoutineDraft) -> Unit,
) {
    val color = HabitColors.forPalette(draft.color.palette, HpTheme.colors.isDark).color
    HpMoreOptions(expanded = expanded, onToggle = onToggle, summary = ringSummary(draft)) {
        Column(verticalArrangement = Arrangement.spacedBy(HpSpace.XL)) {
            EndTime(draft = draft, onEdit = onEdit)
            HpFormSection(
                title = stringResource(R.string.tiles_rings_on),
                trailing = ringDaysText(draft.days),
                hint = if (draft.days == WeekdayMask.NONE) stringResource(R.string.tiles_no_days_picked) else null,
            ) {
                HpDaysPicker(
                    mask = draft.days,
                    onChange = { days -> onEdit { copy(weekdays = days.bits) } },
                    selectedColor = color,
                )
            }
            if (draft.ringing) {
                Sounds(selected = draft.sound, onSelect = { sound -> onEdit { copy(sound = sound) } })
                Vibrations(
                    selected = draft.vibration,
                    onSelect = { vibration -> onEdit { copy(vibration = vibration) } },
                )
            }
        }
    }
}

@Composable
private fun ringSummary(draft: RoutineDraft): String {
    val time = draft.time
    val end = time?.end
    return listOfNotNull(
        end?.let { stringResource(R.string.tiles_until, clockText(it)) },
        if (draft.days == WeekdayMask.NONE) stringResource(R.string.tiles_wont_ring) else ringDaysText(draft.days),
        if (draft.ringing) alertText(sound = draft.sound, vibration = draft.vibration) else null,
    ).joinToString(" · ")
}

@Composable
private fun EndTime(draft: RoutineDraft, onEdit: (RoutineDraft.() -> RoutineDraft) -> Unit) {
    val time = draft.time
    val duration = time?.let { durationText(it) }
    val at = clockText(LocalTime.of(draft.endMinute / MINUTES_PER_HOUR, draft.endMinute % MINUTES_PER_HOUR))
    HpFormSection(title = stringResource(R.string.tiles_end_time)) {
        SwitchCard(
            icon = HpUiIcons.CLOCK,
            title = stringResource(R.string.tiles_end_time),
            subtitle = when {
                !draft.hasEnd -> stringResource(R.string.tiles_off)
                duration != null -> stringResource(R.string.tiles_end_with_duration, at, duration)
                else -> at
            },
            checked = draft.hasEnd,
            onCheckedChange = { on -> onEdit { withEnd(on) } },
        ) {
            HpTimeStepper(
                minutesOfDay = draft.endMinute,
                onChange = { minute -> onEdit { copy(endMinute = minute) } },
                large = false,
            )
        }
    }
}

@Composable
private fun Sounds(selected: RoutineSound, onSelect: (RoutineSound) -> Unit) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R24)
    HpFormSection(title = stringResource(R.string.tiles_sound)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(color = colors.card, shape = shape)
                .border(width = 1.dp, color = colors.hairBorder, shape = shape)
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(HpSpace.XS),
        ) {
            for (sound in RoutineSound.entries) {
                SoundRow(sound = sound, selected = sound == selected, onSelect = { onSelect(sound) })
            }
        }
    }
}

@Composable
private fun SoundRow(sound: RoutineSound, selected: Boolean, onSelect: () -> Unit) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R18)
    val name = soundName(sound)
    val hint = soundHint(sound)
    val description = stringResource(R.string.tiles_sound_row, name, hint)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hpPress(onClick = onSelect, pressedScale = 0.98f)
            .background(color = if (selected) colors.raised else Color.Transparent, shape = shape)
            .border(width = 1.dp, color = if (selected) colors.raisedBorder else Color.Transparent, shape = shape)
            .clearAndSetSemantics {
                contentDescription = description
                this.selected = selected
                role = Role.RadioButton
                onClick {
                    onSelect()
                    true
                }
            }
            .defaultMinSize(minHeight = 58.dp)
            .padding(horizontal = HpSpace.M, vertical = HpSpace.S),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HpSpace.M),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .background(color = if (selected) colors.reverse else Color.Transparent, shape = CircleShape)
                .border(
                    width = 2.dp,
                    color = if (selected) Color.Transparent else colors.lineStrong,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Box(modifier = Modifier.size(8.dp).background(colors.reverseInk, CircleShape))
        }
        Column(modifier = Modifier.weight(1f)) {
            BasicText(text = name, style = HpType.body(weight = FontWeight.Bold, color = colors.ink))
            BasicText(text = hint, style = HpType.body(sizeSp = 14f, weight = FontWeight.Medium, color = colors.muted))
        }
    }
}

@Composable
private fun Vibrations(selected: RoutineVibration, onSelect: (RoutineVibration) -> Unit) {
    HpFormSection(title = stringResource(R.string.tiles_vibration)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NoVibration(
                selected = selected == RoutineVibration.NONE,
                onSelect = { onSelect(RoutineVibration.NONE) },
            )
            for (row in RoutineVibration.entries.filter { it != RoutineVibration.NONE }.chunked(2)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (vibration in row) {
                        VibrationTile(
                            vibration = vibration,
                            selected = vibration == selected,
                            onSelect = { onSelect(vibration) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size < 2) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** One choice's card, reversed while chosen. */
@Composable
private fun Modifier.choice(selected: Boolean, description: String, onSelect: () -> Unit): Modifier {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R22)
    return hpPress(onClick = onSelect, pressedScale = 0.97f)
        .background(color = if (selected) colors.reverse else colors.card, shape = shape)
        .border(width = 1.dp, color = if (selected) Color.Transparent else colors.hairBorder, shape = shape)
        .clearAndSetSemantics {
            contentDescription = description
            this.selected = selected
            role = Role.RadioButton
            onClick {
                onSelect()
                true
            }
        }
}

@Composable
private fun NoVibration(selected: Boolean, onSelect: () -> Unit) {
    val colors = HpTheme.colors
    val name = vibrationName(RoutineVibration.NONE)
    val hint = vibrationHint(RoutineVibration.NONE)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .choice(selected, stringResource(R.string.tiles_sound_row, name, hint), onSelect)
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = HpSpace.L, vertical = HpSpace.S),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        BasicText(
            text = name,
            style = HpType.body(
                sizeSp = 15f,
                weight = FontWeight.Bold,
                color = if (selected) colors.reverseInk else colors.ink,
            ),
        )
        BasicText(
            text = hint,
            modifier = Modifier.weight(1f),
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.SemiBold,
                color = if (selected) colors.reverseInk else colors.muted,
                textAlign = TextAlign.End,
            ),
        )
    }
}

@Composable
private fun VibrationTile(
    vibration: RoutineVibration,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val name = vibrationName(vibration)
    val description = stringResource(R.string.tiles_sound_row, name, vibrationHint(vibration))
    Column(
        modifier = modifier
            .choice(selected, description, onSelect)
            .defaultMinSize(minHeight = 80.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(HpSpace.M),
    ) {
        BasicText(
            text = name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(
                sizeSp = 15f,
                weight = FontWeight.Bold,
                color = if (selected) colors.reverseInk else colors.ink,
            ),
        )
        VibrationBars(vibration = vibration, color = if (selected) colors.accent else colors.offSurface)
    }
}

@Composable
private fun VibrationBars(vibration: RoutineVibration, color: Color) {
    Row(modifier = Modifier.height(14.dp), verticalAlignment = Alignment.CenterVertically) {
        for (width in bars(vibration)) {
            if (width < 0) {
                Spacer(modifier = Modifier.width((-width).dp))
            } else {
                Box(
                    modifier = Modifier
                        .width(width.dp)
                        .height(12.dp)
                        .background(color = color, shape = RoundedCornerShape(4.dp)),
                )
            }
        }
    }
}
