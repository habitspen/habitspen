package com.habitspen.feature.stats

import com.habitspen.feature.stats.figures.TrendDay
import com.habitspen.feature.stats.trend.TrendGeometry
import com.habitspen.feature.stats.trend.chartAverage
import com.habitspen.feature.stats.trend.datedIndices
import com.habitspen.feature.stats.trend.scoreRuns
import org.junit.jupiter.api.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Where the trend chart puts its days and scores (S-03). */
class TrendChartTest {

    private val chart = TrendGeometry(left = 10f, right = 110f, top = 0f, baseline = 100f, count = 11)

    private fun days(scores: List<Int?>) =
        scores.mapIndexed { index, score -> TrendDay(TODAY.minusDays(scores.size - index.toLong()), score, score) }

    @Test
    fun `days are spread from the left edge to the right`() {
        assertEquals(expected = 10f, actual = chart.x(0))
        assertEquals(expected = 110f, actual = chart.x(10))
        assertEquals(expected = 25f, actual = chart.y(75))
    }

    @Test
    fun `a touch reads the nearest day and never one outside the chart`() {
        assertEquals(expected = 3, actual = chart.indexAt(42f))
        assertEquals(expected = 0, actual = chart.indexAt(-50f))
        assertEquals(expected = 10, actual = chart.indexAt(500f))
    }

    @Test
    fun `four days are dated, and none on an empty chart`() {
        assertContentEquals(expected = listOf(0, 10, 19, 29), actual = datedIndices(30))
        assertContentEquals(expected = emptyList(), actual = datedIndices(0))
    }

    @Test
    fun `a day without a score breaks the line and leaves the average alone`() {
        val days = days(listOf(40, 60, null, null, 80))

        val runs = scoreRuns(days).map { run -> run.map { it.first } }

        assertContentEquals(expected = listOf(listOf(0, 1), listOf(4)), actual = runs)
        assertEquals(expected = 60, actual = chartAverage(days))
        assertNull(chartAverage(days(listOf(null, null))))
    }
}
