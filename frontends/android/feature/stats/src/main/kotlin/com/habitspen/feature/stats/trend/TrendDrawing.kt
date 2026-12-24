package com.habitspen.feature.stats.trend

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import com.habitspen.feature.stats.figures.TrendDay

internal val CHART_HEIGHT = 204.dp
internal val CHART_LEFT = 46.dp
internal val CHART_RIGHT = 8.dp
private val TOP = 10.dp
private val BASELINE = 164.dp
private val DATE_GAP = 12.dp
private val CLIP_MARGIN = 6.dp
private val DAILY_WIDTH = 1.8.dp
private val AVERAGE_WIDTH = 3.2.dp
private val DAILY_DOT = 3.dp
private val AVERAGE_DOT = 4.dp
private val DASH = 3.5.dp
private const val FILL_LIGHT = 0.12f
private const val FILL_DARK = 0.16f
private val GRID = listOf(0, 25, 50, 75, 100)

/** The colours of the chart. */
internal data class TrendColors(
    val grid: Color,
    val accent: Color,
    val daily: Color,
    val ink: Color,
    val ring: Color,
    val isDark: Boolean,
)

/** The words written beside and under the chart, already laid out. */
internal class TrendLabels(val scores: List<TextLayoutResult>, val dates: List<TextLayoutResult>)

internal val gridValues: List<Int> get() = GRID

internal fun DrawScope.geometryFor(count: Int): TrendGeometry = TrendGeometry(
    left = CHART_LEFT.toPx(),
    right = size.width - CHART_RIGHT.toPx(),
    top = TOP.toPx(),
    baseline = BASELINE.toPx(),
    count = count,
)

/** The grid with its percentages and the four dates. */
internal fun DrawScope.drawFrame(geometry: TrendGeometry, count: Int, labels: TrendLabels, colors: TrendColors) {
    GRID.forEachIndexed { index, value ->
        val y = geometry.y(value)
        drawLine(
            color = colors.grid,
            start = Offset(x = CHART_LEFT.toPx(), y = y),
            end = Offset(x = size.width - CHART_RIGHT.toPx(), y = y),
            strokeWidth = 1.dp.toPx(),
        )
        val label = labels.scores[index]
        drawText(label, topLeft = Offset(x = 0f, y = y - label.size.height / 2f))
    }
    val dated = datedIndices(count)
    dated.forEachIndexed { place, index ->
        val label = labels.dates[place]
        val x = geometry.x(index)
        val from = when (place) {
            0 -> x
            dated.lastIndex -> x - label.size.width
            else -> x - label.size.width / 2f
        }
        val furthest = (size.width - label.size.width).coerceAtLeast(0f)
        val left = from.coerceIn(
            minimumValue = (CHART_LEFT - 4.dp).toPx().coerceAtMost(furthest),
            maximumValue = furthest,
        )
        drawText(label, topLeft = Offset(x = left, y = geometry.baseline + DATE_GAP.toPx()))
    }
}

/** The two lines, drawn from the left up to [progress] of the way. */
internal fun DrawScope.drawLines(geometry: TrendGeometry, days: List<TrendDay>, colors: TrendColors, progress: Float) {
    val margin = CLIP_MARGIN.toPx()
    val start = geometry.x(0)
    val end = start + (geometry.x(days.lastIndex.coerceAtLeast(1)) - start) * progress
    clipRect(left = start - margin, top = 0f, right = end + margin, bottom = geometry.baseline + margin) {
        val average = days.mapIndexedNotNull { index, day ->
            day.average?.let { Offset(x = geometry.x(index), y = geometry.y(it)) }
        }
        if (average.size > 1) drawFill(average, geometry, colors, progress)
        for (run in scoreRuns(days)) {
            val points = run.map { (index, score) -> Offset(x = geometry.x(index), y = geometry.y(score)) }
            drawRun(points = points, color = colors.daily, width = DAILY_WIDTH.toPx(), dot = DAILY_DOT.toPx())
        }
        drawRun(points = average, color = colors.accent, width = AVERAGE_WIDTH.toPx(), dot = AVERAGE_DOT.toPx())
    }
}

private fun lineThrough(points: List<Offset>): Path = Path().apply {
    moveTo(x = points.first().x, y = points.first().y)
    for (point in points.drop(1)) lineTo(x = point.x, y = point.y)
}

private fun DrawScope.drawFill(points: List<Offset>, geometry: TrendGeometry, colors: TrendColors, progress: Float) {
    val area = lineThrough(points).apply {
        lineTo(x = points.last().x, y = geometry.baseline)
        lineTo(x = points.first().x, y = geometry.baseline)
        close()
    }
    val alpha = (if (colors.isDark) FILL_DARK else FILL_LIGHT) * progress
    drawPath(area, colors.accent.copy(alpha = alpha))
}

/** A line through [points], or a dot when there is only one. */
private fun DrawScope.drawRun(points: List<Offset>, color: Color, width: Float, dot: Float) {
    if (points.size == 1) drawCircle(color, dot, points.first())
    if (points.size > 1) {
        drawPath(lineThrough(points), color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** The dashed line and the two rings on the day being read. */
internal fun DrawScope.drawReading(geometry: TrendGeometry, day: TrendDay, index: Int, colors: TrendColors) {
    val x = geometry.x(index)
    val dash = DASH.toPx()
    drawLine(
        color = colors.ink,
        start = Offset(x = x, y = geometry.top),
        end = Offset(x = x, y = geometry.baseline),
        strokeWidth = 1.5.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)),
    )
    day.score?.let {
        drawRing(
            at = Offset(x = x, y = geometry.y(it)),
            radius = 5.dp.toPx(),
            width = 2.dp.toPx(),
            color = colors.daily,
            inside = colors.ring,
        )
    }
    day.average?.let {
        drawRing(
            at = Offset(x = x, y = geometry.y(it)),
            radius = 6.dp.toPx(),
            width = 3.dp.toPx(),
            color = colors.accent,
            inside = colors.ring,
        )
    }
}

private fun DrawScope.drawRing(at: Offset, radius: Float, width: Float, color: Color, inside: Color) {
    drawCircle(inside, radius, at)
    drawCircle(color, radius, at, style = Stroke(width))
}
