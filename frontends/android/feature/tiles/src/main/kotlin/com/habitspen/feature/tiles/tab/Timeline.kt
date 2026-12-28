package com.habitspen.feature.tiles.tab

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.formatMinutesOfDay
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.icons.resolveHabitIcon
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.minuteOfDay
import com.habitspen.core.ui.download.DownloadPlaceholder
import com.habitspen.core.ui.download.DownloadShape
import com.habitspen.core.ui.download.LocalSyncNews
import com.habitspen.core.ui.startsInText
import com.habitspen.feature.tiles.R
import java.time.LocalTime

private val TIME_WIDTH = 62.dp
private const val TIME_LINE = 1.15f
private val RAIL_WIDTH = 22.dp

/** A stop has several chips, and most lists of habits push the timeline off the screen. */
private const val STOPS_AT_ONCE = 4
private val STOP_GUESS = 104.dp

/** With more chips than this only the stops near the screen are kept: a full phone has 65,536. */
private const val MANY_CHIPS = 512

/** Where the rail changes from the line above a dot to the line below it. */
private val RAIL_TURN = 11.dp

/** Today's Routines in time order, each with its habits to tick (`today_timeline.dart`). */
@Composable
internal fun TodayTimeline(stops: List<TimelineStop>, onTick: (TimelineChip) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        BasicText(
            text = stringResource(R.string.tiles_timeline_title),
            style = HpType.display(
                sizeSp = 22f,
                weight = FontWeight.SemiBold,
                color = colors.ink,
                letterSpacingSp = -0.3f,
                lineHeightMultiple = 1.2f,
            ),
        )
        BasicText(
            text = stringResource(R.string.tiles_timeline_body),
            style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.4f),
            modifier = Modifier.padding(top = HpSpace.XS, bottom = HpSpace.L),
        )
        if (stops.isEmpty() && LocalSyncNews.current.arrivingRows != null) {
            DownloadPlaceholder(DownloadShape.TIMELINE)
        } else if (stops.isEmpty()) {
            BasicText(
                text = stringResource(R.string.tiles_timeline_empty),
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.Medium,
                    color = colors.muted,
                    lineHeightMultiple = HpType.INHERITED_LINE,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .hpSurface(colors = colors, cornerRadius = HpRadii.R20, color = colors.card)
                    .hpInsideEdge()
                    .padding(horizontal = HpSpace.L, vertical = 18.dp),
            )
        }
        val isHeavy = remember(stops) { stops.sumOf { it.chips.size } > MANY_CHIPS }
        NearColumn(
            rows = stops,
            near = rememberNearRows(atOnce = if (isHeavy) 0 else STOPS_AT_ONCE, keepsFarRows = !isHeavy),
            keyOf = { it.id.value },
            guess = { STOP_GUESS },
        ) { index, stop ->
            StopRow(stop = stop, first = index == 0, last = index == stops.lastIndex, onTick = onTick)
        }
    }
}

// Reason: FlowRow is how these wrap onto a second line.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StopRow(stop: TimelineStop, first: Boolean, last: Boolean, onTick: (TimelineChip) -> Unit) {
    LocalRowProbe.current?.invoke(stop.id.value)
    val colors = HpTheme.colors
    Row(modifier = Modifier.fillMaxWidth().rail(stop = stop, first = first, last = last)) {
        StopTime(time = stop.time)
        Spacer(modifier = Modifier.width(RAIL_WIDTH + 12.dp))
        Column(
            modifier = Modifier.weight(1f).padding(bottom = if (last) 0.dp else 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = stop.name,
                    modifier = Modifier.padding(end = HpSpace.S),
                    style = HpType.body(
                        sizeSp = 17f,
                        weight = FontWeight.Bold,
                        color = colors.ink,
                        lineHeightMultiple = 1.2f,
                    ),
                )
                StatusPill(stop = stop)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
                verticalArrangement = Arrangement.spacedBy(HpSpace.S),
            ) {
                for (chip in stop.chips) {
                    key(chip.look.id.value) { Chip(chip = chip, onClick = { onTick(chip) }) }
                }
            }
        }
    }
}

@Composable
private fun StopTime(time: LocalTime?) {
    val colors = HpTheme.colors
    val is24Hour = HpTheme.is24Hour
    val written = time?.let { formatMinutesOfDay(minutesOfDay = it.minuteOfDay, is24Hour = is24Hour) }
        ?: stringResource(R.string.tiles_any)
    val half = written.substringAfter(' ', missingDelimiterValue = "")
    Column(modifier = Modifier.width(TIME_WIDTH), horizontalAlignment = Alignment.End) {
        BasicText(
            text = written.substringBefore(' '),
            style = HpType.display(
                sizeSp = 16f,
                weight = FontWeight.SemiBold,
                color = colors.ink,
                lineHeightMultiple = TIME_LINE,
                textAlign = TextAlign.End,
            ),
        )
        if (half.isNotEmpty()) {
            BasicText(
                text = half,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.SemiBold,
                    color = colors.muted,
                    lineHeightMultiple = TIME_LINE,
                ),
            )
        }
    }
}

/** The line through the column of dots, and this stop's dot. */
@Composable
private fun Modifier.rail(stop: TimelineStop, first: Boolean, last: Boolean): Modifier {
    val colors = HpTheme.colors
    val color = HabitColors.forRoutine(stop.color, colors.isDark).color
    return drawBehind {
        val turn = RAIL_TURN.toPx()
        val line = 2.dp.toPx()
        val x = TIME_WIDTH.toPx() + 6.dp.toPx() + RAIL_WIDTH.toPx() / 2
        val left = x - line / 2
        if (!first) {
            drawRect(
                color = colors.lineStrong,
                topLeft = Offset(x = left, y = 0f),
                size = Size(width = line, height = turn),
            )
        }
        if (!last) {
            val below = Size(width = line, height = size.height - turn)
            drawRect(color = colors.lineStrong, topLeft = Offset(x = left, y = turn), size = below)
        }
        dot(
            center = Offset(x = x, y = turn),
            stop = stop,
            color = color,
            inside = colors.background,
            edge = colors.lineStrong,
        )
    }
}

@Composable
private fun StatusPill(stop: TimelineStop) {
    val colors = HpTheme.colors
    val color = HabitColors.forRoutine(stop.color, colors.isDark).color
    val look = pillLook(stop = stop, color = color)
    val shape = RoundedCornerShape(HpRadii.FULL)
    Row(
        modifier = Modifier
            .background(color = look.fill, shape = shape)
            .then(look.edge?.let { Modifier.border(1.dp, it, shape) } ?: Modifier)
            .hpInsideEdge()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (stop.done) HpIcon(icon = HpUiIcons.CHECK, size = 13.dp, tint = look.text)
        BasicText(
            text = statusText(stop.status),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.Bold,
                color = look.text,
                lineHeightMultiple = HpType.INHERITED_LINE,
            ),
        )
    }
}

private data class PillLook(val text: Color, val fill: Color, val edge: Color?)

@Composable
private fun pillLook(stop: TimelineStop, color: Color): PillLook {
    val colors = HpTheme.colors
    val dark = colors.isDark
    return when {
        stop.featured -> PillLook(text = color, fill = color.copy(alpha = 0.14f), edge = null)

        stop.done -> PillLook(
            text = if (dark) color else HabitColors.doneRowMuted(colors),
            fill = color.copy(alpha = if (dark) 0.20f else 0.15f),
            edge = color.copy(alpha = if (dark) 0.34f else 0.28f),
        )

        else -> PillLook(text = colors.muted, fill = colors.card, edge = colors.hairBorder)
    }
}

@Composable
private fun statusText(status: StopStatus): String = when (status) {
    StopStatus.Done -> stringResource(R.string.tiles_status_done)
    StopStatus.Later -> stringResource(R.string.tiles_status_later)
    is StopStatus.Left -> pluralStringResource(id = R.plurals.tiles_status_left, count = status.count, status.count)
    is StopStatus.StartsIn -> startsInText(status.minutes)
}

/** A filled dot once done, a haloed ring for the Routine that matters now, else a plain ring. */
private fun DrawScope.dot(center: Offset, stop: TimelineStop, color: Color, inside: Color, edge: Color) {
    val radius = 7.dp.toPx()
    if (stop.done) {
        drawCircle(color = color, radius = radius, center = center)
        return
    }
    if (stop.featured) drawCircle(color = color.copy(alpha = 0.18f), radius = 11.dp.toPx(), center = center)
    val ring = if (stop.featured) 3.dp.toPx() else 2.dp.toPx()
    drawCircle(color = inside, radius = radius, center = center)
    drawCircle(
        color = if (stop.featured) color else edge,
        radius = radius - ring / 2,
        center = center,
        style = Stroke(width = ring),
    )
}

/** One habit on a stop; a tap ticks it or takes the tick back. */
@Composable
private fun Chip(chip: TimelineChip, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val color = HabitColors.forPalette(chip.look.color.palette, colors.isDark).color
    val state = stringResource(if (chip.done) R.string.tiles_chip_done else R.string.tiles_chip_not_done)
    val description = stringResource(R.string.tiles_chip, chip.look.name, state)
    val shape = RoundedCornerShape(HpRadii.FULL)
    Box(
        modifier = Modifier
            .hpPress(onClick = onClick, pressedScale = 0.96f, haptic = HapticTick.LIGHT)
            .clearAndSetSemantics {
                contentDescription = description
                toggleableState = ToggleableState(chip.done)
                onClick {
                    onClick()
                    true
                }
            }
            .defaultMinSize(minHeight = 48.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 40.dp)
                .background(
                    color = if (chip.done) color.copy(alpha = if (colors.isDark) 0.18f else 0.12f) else colors.card,
                    shape = shape,
                )
                .border(1.dp, if (chip.done) color.copy(alpha = 0.28f) else colors.hairBorder, shape)
                .padding(start = 6.dp, top = 6.dp, end = 13.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
        ) {
            ChipIcon(chip = chip, color = color)
            BasicText(
                text = chip.look.name,
                modifier = Modifier.weight(1f, fill = false),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.ink)
                    .forName(chip.look.name),
            )
            if (chip.done) HpIcon(icon = HpUiIcons.CHECK, size = 14.dp, tint = color)
        }
    }
}

@Composable
private fun ChipIcon(chip: TimelineChip, color: Color) {
    Box(
        modifier = Modifier.size(32.dp).background(color.copy(alpha = if (chip.done) 0.24f else 0.14f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = resolveHabitIcon(icon = chip.look.icon, kind = chip.look.kind, color = chip.look.color),
            size = 18.dp,
            active = chip.done,
            tint = color,
            fillColor = color.copy(alpha = 0.25f),
            accent = color,
        )
    }
}
