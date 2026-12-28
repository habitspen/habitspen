package com.habitspen.feature.tiles.tab

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.formatMinutesOfDay
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.icons.resolveRoutineIconName
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.minuteOfDay
import com.habitspen.core.ui.download.DownloadPlaceholder
import com.habitspen.core.ui.download.DownloadShape
import com.habitspen.core.ui.download.LocalSyncNews
import com.habitspen.core.ui.ringDaysText
import com.habitspen.feature.tiles.R

private const val ROW_PRESSED_SCALE = 0.98f
private const val DONE_EDGE_DARK = 0.34f
private const val DONE_EDGE_LIGHT = 0.28f

/** The Routines segment: every Routine in day order, then **New routine**. */
@Composable
internal fun RoutinesPane(state: TilesUiState, actions: TilesActions) {
    if (state.routines.isEmpty() && LocalSyncNews.current.arrivingRows != null) {
        DownloadPlaceholder(DownloadShape.TILES_ROUTINES)
        return
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        val rowHeight = rowGuess()
        NearColumn(
            rows = state.routines,
            near = rememberNearRows(atOnce = ROWS_AT_ONCE),
            keyOf = { it.id.value },
            guess = { rowHeight + HpSpace.M },
        ) { _, row ->
            RoutineRow(
                row = row,
                onClick = { actions.onEditRoutine(row.id.value) },
                modifier = Modifier.padding(bottom = HpSpace.M),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(HpSpace.M)) {
            NewRoutineButton(onClick = actions.onNewRoutine)
            BasicText(
                text = stringResource(R.string.tiles_routines_about),
                style = HpType.body(sizeSp = 14f, color = HpTheme.colors.muted, lineHeightMultiple = 1.4f),
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}

/** "7:00 PM", "6:30–8:00 AM" or "06:30–08:00"; "Any" without a time (`formatRoutineTimeRange`). */
@Composable
internal fun timeSummary(time: RoutineTime?): String {
    if (time == null) return stringResource(R.string.tiles_any)
    val is24Hour = HpTheme.is24Hour
    val start = formatMinutesOfDay(minutesOfDay = time.start.minuteOfDay, is24Hour = is24Hour)
    val end = time.end?.let { formatMinutesOfDay(minutesOfDay = it.minuteOfDay, is24Hour = is24Hour) }
        ?: return start
    // "6:30 AM" to "8:00 AM" is written "6:30–8:00 AM".
    val half = end.substringAfter(' ', missingDelimiterValue = "")
    val from = if (half.isNotEmpty() && start.endsWith(half)) start.substringBefore(' ') else start
    return "$from–$end"
}

/** "rings every day", "Muted", or why it stays quiet; null without a time. */
@Composable
private fun ringText(row: RoutineRowState): String? = when {
    row.time == null -> null
    row.days == WeekdayMask.NONE -> stringResource(R.string.tiles_muted)
    row.habitCount == 0 -> stringResource(R.string.tiles_wont_ring_without_habits)
    else -> stringResource(R.string.tiles_rings, ringDaysText(row.days))
}

@Composable
internal fun RoutineRow(row: RoutineRowState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val color = HabitColors.forRoutine(row.color, colors.isDark).color
    val meta = listOfNotNull(
        timeSummary(row.time),
        pluralStringResource(id = R.plurals.tiles_habit_count, count = row.habitCount, row.habitCount),
        ringText(row),
    ).joinToString(" · ")
    val template = if (row.doneToday) R.string.tiles_routine_row_done else R.string.tiles_routine_row
    val description = stringResource(template, row.name, meta)
    val shape = RoundedCornerShape(HpRadii.R20)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .hpPress(onClick = onClick, pressedScale = ROW_PRESSED_SCALE)
            .hpTopHighlight(colors.hairTopHighlight, HpRadii.R20)
            .background(
                color = if (row.doneToday) HabitColors.doneRowColor(color, colors) else colors.card,
                shape = shape,
            )
            .border(
                width = 1.dp,
                color = if (row.doneToday) {
                    color.copy(alpha = if (colors.isDark) DONE_EDGE_DARK else DONE_EDGE_LIGHT)
                } else {
                    colors.hairBorder
                },
                shape = shape,
            )
            .describedAs(description)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.padding(end = HpSpace.M).size(42.dp).background(color, RoundedCornerShape(HpRadii.R14)),
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(icon = resolveRoutineIconName(row.icon), size = 22.dp, tint = colors.switchKnob)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(
                text = row.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = rowTitleStyle(color = colors.ink).forName(row.name),
            )
            val metaColor = if (row.doneToday) HabitColors.doneRowMuted(colors) else colors.muted
            BasicText(
                text = meta,
                style = rowSubtitleStyle(color = metaColor),
            )
        }
        if (row.doneToday) DoneMark(color = color)
        Spacer(modifier = Modifier.width(HpSpace.S))
        HpIcon(icon = HpUiIcons.CR, size = 18.dp, tint = colors.muted)
    }
}

/** The tick on a Routine whose habits are all done today. */
@Composable
private fun DoneMark(color: Color) {
    Box(
        modifier = Modifier.padding(start = HpSpace.S).size(22.dp).background(color, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(icon = HpUiIcons.CHECK, size = 13.dp, tint = HpTheme.colors.switchKnob)
    }
}

/** The dashed **New routine** button. */
@Composable
private fun NewRoutineButton(onClick: () -> Unit) {
    val colors = HpTheme.colors
    val label = stringResource(R.string.tiles_routine_new_title)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .hpPress(onClick = onClick, pressedScale = ROW_PRESSED_SCALE)
            .drawBehind {
                val stroke = 1.8.dp.toPx()
                drawRoundRect(
                    color = colors.lineStrong,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(width = size.width - stroke, height = size.height - stroke),
                    cornerRadius = CornerRadius(HpRadii.R20.toPx()),
                    style = Stroke(
                        width = stroke,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())),
                    ),
                )
            }
            .padding(HpSpace.M),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S, Alignment.CenterHorizontally),
    ) {
        HpIcon(icon = HpUiIcons.PLUS, size = 18.dp, tint = colors.muted)
        BasicText(text = label, style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = colors.muted))
    }
}
