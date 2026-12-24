package com.habitspen.feature.stats.trend

import com.habitspen.feature.stats.figures.TrendDay
import kotlin.math.roundToInt

private const val DATES = 4
private const val FULL = 100f

/** Where the days and the scores of the trend stand, in pixels. */
internal class TrendGeometry(
    private val left: Float,
    right: Float,
    val top: Float,
    val baseline: Float,
    private val count: Int,
) {
    private val span = (right - left).coerceAtLeast(1f)
    private val steps = (count - 1).coerceAtLeast(1)

    fun x(index: Int): Float = left + index * span / steps

    fun y(percent: Int): Float = baseline - percent.coerceIn(
        minimumValue = 0,
        maximumValue = FULL.toInt(),
    ) / FULL * (baseline - top)

    /** The day nearest to [atX]. */
    fun indexAt(atX: Float): Int {
        val along = ((atX - left) / span).coerceIn(minimumValue = 0f, maximumValue = 1f)
        return (along * (count - 1)).roundToInt().coerceAtLeast(0)
    }
}

/** The four days whose dates are written under the chart: the ends and the two thirds between. */
internal fun datedIndices(count: Int): List<Int> =
    if (count == 0) emptyList() else (0 until DATES).map { (it * (count - 1) / (DATES - 1f)).roundToInt() }

/** The daily scores as the runs a line is drawn through; a day without a score ends a run. */
internal fun scoreRuns(days: List<TrendDay>): List<List<Pair<Int, Int>>> {
    val runs = mutableListOf<List<Pair<Int, Int>>>()
    val run = mutableListOf<Pair<Int, Int>>()
    days.forEachIndexed { index, day ->
        val score = day.score
        if (score != null) {
            run.add(index to score)
        } else if (run.isNotEmpty()) {
            runs.add(run.toList())
            run.clear()
        }
    }
    if (run.isNotEmpty()) runs.add(run)
    return runs
}

/** The mean of the daily scores on the chart, for the sentence a screen reader says. */
internal fun chartAverage(days: List<TrendDay>): Int? {
    val scores = days.mapNotNull { it.score }
    return if (scores.isEmpty()) null else scores.average().roundToInt()
}
