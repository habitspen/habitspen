package com.habitspen.feature.stats.trend

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.dayMonth
import com.habitspen.feature.stats.R
import com.habitspen.feature.stats.figures.TrendDay
import com.habitspen.feature.stats.page.CARD_RADIUS
import com.habitspen.feature.stats.page.dayLabel
import java.time.LocalDate
import kotlin.math.roundToInt

private const val DRAW_MS = 650
private val LEGEND_HEIGHT = 40.dp

/**
 * **Daily score** over the last days, with the 7-day average (S-03). [read] is the day being read,
 * by its place in [days]; [onRead] changes it, with null to let go.
 */
@Composable
internal fun TrendCard(
    days: List<TrendDay>,
    today: LocalDate,
    read: () -> Int?,
    onRead: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    LocalTrendProbe.current?.invoke(TrendPart.CARD)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .hpSurface(colors, CARD_RADIUS, colors.card)
            .hpInsideEdge()
            .padding(start = HpSpace.L, end = HpSpace.L, top = 18.dp, bottom = 14.dp),
    ) {
        BasicText(
            text = stringResource(R.string.stats_trend_title, days.size),
            style = HpType.heading(sizeSp = 20f, color = colors.ink, letterSpacingSp = -0.3f),
            modifier = Modifier.padding(horizontal = 2.dp).padding(bottom = HpSpace.M),
        )
        if (days.none { it.score != null }) {
            BasicText(
                text = stringResource(R.string.stats_trend_none),
                style = HpType.body(sizeSp = 15f, color = colors.muted),
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 20.dp),
            )
        } else {
            val shown = { read()?.takeIf { it in days.indices } }
            Box {
                TrendChart(days = days, read = shown, onRead = onRead)
                ChartSpeech(
                    days = days,
                    today = today,
                    read = shown,
                    onRead = onRead,
                    modifier = Modifier.matchParentSize(),
                )
            }
            Legend(days = days, today = today, read = shown)
        }
    }
}

@Composable
private fun TrendChart(days: List<TrendDay>, read: () -> Int?, onRead: (Int?) -> Unit) {
    val colors = HpTheme.colors
    LocalTrendProbe.current?.invoke(TrendPart.CHART)
    val motion = HpTheme.motion
    val drawn = remember { Animatable(0f) }
    // A new range draws itself in; a new tick on the same range doesn't.
    LaunchedEffect(days.size) {
        drawn.snapTo(0f)
        drawn.animateTo(1f, motion.slide(durationMs = DRAW_MS, easing = HpEasing.EaseOut))
    }
    val palette = TrendColors(
        grid = colors.line,
        accent = colors.accent,
        daily = HpColors.chartDaily(colors.isDark),
        ink = colors.ink,
        ring = if (colors.isDark) colors.background else colors.switchKnob,
        isDark = colors.isDark,
    )
    // Painted by hand, as today's app paints them: the font's own line.
    val labelStyle = HpType.body(14f, FontWeight.SemiBold, colors.muted, tabular = true, lineHeightMultiple = null)
    val labels = rememberLabels(days, labelStyle)
    val nowRead by rememberUpdatedState(read)
    val nowOnRead by rememberUpdatedState(onRead)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT)
            .chartTouch(count = days.size, read = { nowRead() }, onRead = { nowOnRead(it) }),
    ) {
        val geometry = geometryFor(days.size)
        drawFrame(geometry, days.size, labels, palette)
        drawLines(geometry, days, palette, drawn.value)
        // Read while drawing: a finger moving over the chart redraws it without composing it.
        read()?.let { drawReading(geometry, days[it], it, palette) }
    }
}

/**
 * What a screen reader says about the chart, and how it steps through the days. It lies over the
 * chart, so that a new day being read composes this and not the chart.
 */
@Composable
private fun ChartSpeech(
    days: List<TrendDay>,
    today: LocalDate,
    read: () -> Int?,
    onRead: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    LocalTrendProbe.current?.invoke(TrendPart.SPEECH)
    val spoken = chartSpoken(days, today)
    val at = read()
    val reading = at?.let { readingSpoken(days[it], today) }
    Box(modifier.chartSemantics(days = days, spoken = spoken, reading = reading, read = at, onRead = onRead))
}

private fun Modifier.chartSemantics(
    days: List<TrendDay>,
    spoken: String,
    reading: String?,
    read: Int?,
    onRead: (Int?) -> Unit,
): Modifier = clearAndSetSemantics {
    contentDescription = spoken
    if (reading != null) stateDescription = reading
    val last = days.lastIndex.coerceAtLeast(1)
    progressBarRangeInfo = ProgressBarRangeInfo(
        current = (read ?: days.lastIndex).toFloat(),
        range = 0f..last.toFloat(),
        steps = (last - 1).coerceAtLeast(0),
    )
    setProgress { wanted ->
        // The first step starts at the newest day.
        onRead(if (read == null) days.lastIndex else wanted.roundToInt().coerceIn(days.indices))
        true
    }
}

/** A finger moving along the chart reads its days; a second tap on a day lets go of it. */
private fun Modifier.chartTouch(count: Int, read: () -> Int?, onRead: (Int?) -> Unit): Modifier = pointerInput(count) {
    val dayAt = { x: Float ->
        TrendGeometry(
            left = CHART_LEFT.toPx(),
            right = size.width - CHART_RIGHT.toPx(),
            top = 0f,
            baseline = 1f,
            count = count,
        ).indexAt(x)
    }
    detectChartTouch(
        onDragTo = { onRead(dayAt(it)) },
        onTap = { x -> dayAt(x).let { onRead(if (it == read()) null else it) } },
    )
}

@Composable
internal fun rememberLabels(days: List<TrendDay>, style: TextStyle): TrendLabels {
    val measurer = rememberTextMeasurer()
    val percents = gridValues.map { stringResource(R.string.stats_percent, it) }
    val dates = datedIndices(days.size).map { dayMonth(days[it].day) }
    // Today's app paints these at their own size, whatever the phone's text setting: larger ones run into each other.
    val unscaled = Density(density = LocalDensity.current.density, fontScale = 1f)
    return remember(measurer, percents, dates, style, unscaled) {
        fun measured(text: String) = measurer.measure(text, style, maxLines = 1, density = unscaled)
        TrendLabels(scores = percents.map(::measured), dates = dates.map(::measured))
    }
}

@Composable
private fun chartSpoken(days: List<TrendDay>, today: LocalDate): String {
    val average = chartAverage(days)
    val latest = days.lastOrNull { it.score != null }
    val summary = if (average == null || latest == null) {
        stringResource(R.string.stats_trend_spoken_none)
    } else {
        stringResource(R.string.stats_trend_spoken, average, latest.score ?: 0, dayLabel(latest.day, today))
    }
    return stringResource(R.string.stats_trend_spoken_all, days.size, summary)
}

@Composable
private fun readingSpoken(day: TrendDay, today: LocalDate): String {
    val daily = day.score?.let { stringResource(R.string.stats_percent, it) }
        ?: stringResource(R.string.stats_not_logged)
    val average = day.average?.let { stringResource(R.string.stats_percent, it) }
        ?: stringResource(R.string.stats_none)
    return stringResource(R.string.stats_trend_reading, dayLabel(day.day, today), daily, average)
}

/** How long a line's key is, and how far its words stand from it. */
private class KeySize(val width: Dp, val gap: Dp)

/** What the two lines are, or what they say about the day being read. */
// Reason: FlowRow moves the second line's name below the first when the text is large.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(days: List<TrendDay>, today: LocalDate, read: () -> Int?) {
    val colors = HpTheme.colors
    LocalTrendProbe.current?.invoke(TrendPart.LEGEND)
    val day = read()?.let(days::get)
    val none = "\u2013"
    val daily = HpColors.chartDaily(colors.isDark)
    // Today's app draws the keys longer when the legend names the lines than when it reads a day.
    val key = if (day == null) KeySize(width = 18.dp, gap = 8.dp) else KeySize(width = 14.dp, gap = 6.dp)
    FlowRow(
        modifier = Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(min = LEGEND_HEIGHT),
        horizontalArrangement = Arrangement.spacedBy(if (day == null) 16.dp else 14.dp),
        // From the top of its room, as today's app does: the room is for large text.
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (day == null) {
            LegendKey(stringResource(R.string.stats_legend_average), colors.accent, 3.5.dp, colors.ink, key)
            LegendKey(stringResource(R.string.stats_legend_daily), daily, 2.dp, colors.muted, key)
        } else {
            val score = day.score?.let { stringResource(R.string.stats_percent, it) }
            val average = day.average?.let { stringResource(R.string.stats_percent, it) } ?: none
            LegendWords(dayLabel(day.day, today), colors.ink)
            LegendKey(stringResource(R.string.stats_legend_day_daily, score ?: none), daily, 2.dp, colors.muted, key)
            val averaged = stringResource(R.string.stats_legend_day_average, average)
            LegendKey(averaged, colors.accent, 3.5.dp, colors.ink, key)
        }
    }
    if (day == null) {
        BasicText(
            text = stringResource(R.string.stats_trend_hint),
            style = HpType.body(sizeSp = 14f, color = colors.muted),
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun LegendWords(text: String, color: Color) {
    BasicText(text = text, style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = color, tabular = true))
}

@Composable
private fun LegendKey(text: String, line: Color, thickness: Dp, ink: Color, key: KeySize) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = key.width, height = thickness).background(line, CircleShape))
        Box(Modifier.padding(start = key.gap)) { LegendWords(text, ink) }
    }
}
