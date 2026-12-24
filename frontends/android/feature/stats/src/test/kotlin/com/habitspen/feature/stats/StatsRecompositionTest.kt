package com.habitspen.feature.stats

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.stats.trend.LocalTrendProbe
import com.habitspen.feature.stats.trend.TrendPart
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val CHART = "Daily score, last 30 days."

/** A drag over the chart composes what says the day and nothing else (stage-c.md §7). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class StatsRecompositionTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val composed = mutableListOf<TrendPart>()

    @Test
    public fun `a drag over the chart composes the read-out only`() {
        rule.compose.setContent {
            CompositionLocalProvider(LocalTrendProbe provides { composed += it }) {
                HpTheme {
                    StatsContent(state = sampleState(), actions = StatsActions({}, {}, {}, {}), bottomInset = 0.dp)
                }
            }
        }
        rule.compose.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasContentDescription(CHART, substring = true))
        val chart = rule.compose.onNode(hasContentDescription(CHART, substring = true))
        chart.performTouchInput {
            down(Offset(x = width * 0.4f, y = centerY))
            moveTo(Offset(x = width * 0.6f, y = centerY))
        }
        rule.compose.waitForIdle()
        composed.clear()

        chart.performTouchInput { moveTo(Offset(x = width * 0.8f, y = centerY)) }
        rule.compose.waitForIdle()

        assertEquals(setOf(TrendPart.SPEECH, TrendPart.LEGEND), composed.toSet())
    }
}
