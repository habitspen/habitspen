package com.habitspen.feature.tiles.routine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.controls.formatMinutesOfDay
import com.habitspen.core.designsystem.controls.isPhone24HourFormat
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.icons.resolveHabitIcon
import com.habitspen.core.designsystem.icons.resolveRoutineIconName
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.domain.routine.autoRoutineIcon
import com.habitspen.core.model.Habit
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.ui.ScaleDown
import com.habitspen.core.ui.alertText
import com.habitspen.core.ui.daysText
import com.habitspen.core.ui.durationText
import com.habitspen.feature.tiles.R

/** How many picked habits show as icons before "+N". */
private const val PREVIEW_ICONS = 8

/** Past this text size the days badge goes under the name, so neither is squeezed. */
internal const val LARGE_TEXT_SCALE = 1.5f

private const val PREVIEW_MIX_PERCENT = 13f
private const val ICON_BOX_ALPHA = 0.16f

/** The live preview at the top of the Routine editor. */
@Composable
internal fun RoutinePreview(draft: RoutineDraft, picked: List<Habit>, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val routine = HabitColors.forPalette(draft.color.palette, colors.isDark)
    val background = HabitColors.colorMix(
        foreground = routine.color,
        percent = PREVIEW_MIX_PERCENT,
        background = colors.headerSurface,
    )
    val shape = RoundedCornerShape(HpRadii.R24)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(color = background, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .padding(HpSpace.L),
        verticalArrangement = Arrangement.spacedBy(HpSpace.M),
    ) {
        PreviewName(draft = draft)
        PreviewTime(draft = draft)
        PreviewHabits(draft = draft, picked = picked)
    }
}

@Composable
private fun PreviewName(draft: RoutineDraft) {
    val colors = HpTheme.colors
    val color = HabitColors.forPalette(draft.color.palette, colors.isDark).color
    val name = draft.name.trimWhiteSpace()
    val badgeBelow = LocalDensity.current.fontScale > LARGE_TEXT_SCALE
    val shown = IconKey(draft.icon).takeIf { it.isRoutineIcon } ?: autoRoutineIcon(draft.time?.start)
    Column(verticalArrangement = Arrangement.spacedBy(HpSpace.S)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(color = color.copy(alpha = ICON_BOX_ALPHA), shape = RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center,
            ) {
                HpIcon(icon = resolveRoutineIconName(shown), size = 20.dp, active = true, tint = color, accent = color)
            }
            BasicText(
                text = name.ifEmpty { stringResource(R.string.tiles_routine_new_title) },
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = HpType.display(
                    sizeSp = 21f,
                    weight = FontWeight.SemiBold,
                    color = if (name.isEmpty()) colors.muted else colors.ink,
                ).forName(name),
            )
            if (draft.hasTime && !badgeBelow) DaysBadge(draft)
        }
        if (draft.hasTime && badgeBelow) DaysBadge(draft)
    }
}

@Composable
private fun DaysBadge(draft: RoutineDraft) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(14.dp)
    BasicText(
        text = daysText(draft.days),
        modifier = Modifier
            .background(color = colors.raised, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .padding(horizontal = 11.dp, vertical = 5.dp),
        style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = colors.onSurfaceStrong),
    )
}

@Composable
private fun PreviewTime(draft: RoutineDraft) {
    val colors = HpTheme.colors
    val duration = draft.time?.let { durationText(it) }
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 34.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        HpIcon(icon = HpUiIcons.CLOCK, size = 18.dp, tint = colors.muted)
        Box(modifier = Modifier.weight(1f)) { ScaleDown { TimeRange(draft) } }
        val trailing = duration ?: if (draft.hasTime) null else stringResource(R.string.tiles_no_fixed_time)
        if (trailing != null) {
            BasicText(
                text = trailing,
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.muted),
            )
        }
    }
}

/**
 * "6:30–8:00 AM": AM or PM is written once when both ends share it
 * (`formatRoutineTimeRange`). "Any" without a time.
 */
@Composable
private fun TimeRange(draft: RoutineDraft) {
    val colors = HpTheme.colors
    val context = LocalContext.current
    val is24Hour = remember(context) { isPhone24HourFormat(context) }
    val small = SpanStyle(fontSize = 14.sp, color = colors.muted, fontWeight = FontWeight.SemiBold)
    val any = stringResource(R.string.tiles_any)
    val text = buildAnnotatedString {
        if (!draft.hasTime) {
            append(any)
            return@buildAnnotatedString
        }
        val (start, startHalf) = clockParts(draft.startMinute, is24Hour)
        val end = if (draft.hasEnd) clockParts(draft.endMinute, is24Hour) else null
        append(start)
        if (startHalf != null && startHalf != end?.second) {
            append(' ')
            withStyle(small) { append(startHalf) }
        }
        if (end != null) {
            append('–')
            append(end.first)
            end.second?.let { half ->
                append(' ')
                withStyle(small) { append(half) }
            }
        }
    }
    BasicText(
        text = text,
        maxLines = 1,
        style = HpType.display(sizeSp = 24f, weight = FontWeight.SemiBold, color = colors.ink),
    )
}

/** "6:30" and "AM", or "06:30" alone on a 24-hour phone. */
private fun clockParts(minute: Int, is24Hour: Boolean): Pair<String, String?> {
    val written = formatMinutesOfDay(minutesOfDay = minute, is24Hour = is24Hour)
    return written.substringBefore(' ') to written.substringAfter(' ', missingDelimiterValue = "").ifEmpty { null }
}

// Reason: FlowRow is how chips wrap onto a second line.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewHabits(draft: RoutineDraft, picked: List<Habit>) {
    val colors = HpTheme.colors
    val muted = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.muted)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        val line = Modifier.align(Alignment.CenterVertically)
        for (habit in picked.take(PREVIEW_ICONS)) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(color = colors.raised, shape = CircleShape)
                    .border(width = 1.dp, color = colors.hairBorder, shape = CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                HpIcon(
                    icon = resolveHabitIcon(icon = habit.icon, kind = habit.kind, color = habit.color),
                    size = 16.dp,
                    tint = HabitColors.forPalette(habit.color.palette, colors.isDark).color,
                )
            }
        }
        if (picked.size > PREVIEW_ICONS) {
            BasicText(
                text = stringResource(R.string.tiles_more_habits, picked.size - PREVIEW_ICONS),
                modifier = line,
                style = muted,
            )
        }
        if (picked.isEmpty()) {
            Box(modifier = Modifier.height(34.dp), contentAlignment = Alignment.CenterStart) {
                BasicText(text = stringResource(R.string.tiles_no_habits_yet), style = muted)
            }
        }
        if (draft.hasTime) {
            BasicText(
                text = if (draft.ringing) {
                    alertText(sound = draft.sound, vibration = draft.vibration)
                } else {
                    stringResource(R.string.tiles_muted)
                },
                modifier = line,
                style = muted,
            )
        }
    }
}
