package com.habitspen.feature.stats

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.stats.figures.TrendDay
import com.habitspen.feature.stats.trend.TrendCard
import com.habitspen.feature.stats.trend.rememberLabels
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

private const val DENSITY = 2f

/** S-03. The chart's legend, as today's app draws it under the chart. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class TrendLooksTest {

    @get:Rule
    public val compose = createComposeRule()

    private fun show() {
        val days = List(30) { TrendDay(TODAY.minusDays(30L - it), 50, 50) }
        compose.setContent {
            HpTheme { TrendCard(days = days, today = TODAY, read = { null }, onRead = {}) }
        }
    }

    @Test
    fun `the legend stands 10 under the chart, not in the middle of its room`() {
        show()

        val chart = compose.onNodeWithContentDescription("Daily score", substring = true).fetchSemanticsNode()
        val words = compose.onNodeWithText("7-day average", useUnmergedTree = true).fetchSemanticsNode()

        assertEquals(10f, (words.positionInRoot.y - chart.boundsInRoot.bottom) / DENSITY, 1f)
    }

    @Test
    fun `the daily score has its own grey, and a key 18 wide`() {
        show()

        val words = compose.onNodeWithText("Daily score", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val picture = compose.onRoot().captureToImage().toPixelMap()
        // The key ends 8 before the words and is 18 wide, so 25 before them is still on it.
        val pixel: Color = picture[(words.left - 25 * DENSITY).roundToInt(), words.center.y.roundToInt()]

        assertEquals(HpColors.chartDaily(isDark = false).toArgb(), pixel.toArgb())
    }

    @Test
    fun `the chart's own labels keep their size when the phone's text is large`() {
        val days = List(30) { TrendDay(TODAY.minusDays(30L - it), 50, 50) }
        var normal = 0
        var large = 0
        compose.setContent {
            HpTheme {
                val style = HpType.body(sizeSp = 14f)
                CompositionLocalProvider(LocalDensity provides Density(DENSITY, fontScale = 1f)) {
                    normal = rememberLabels(days, style).scores.first().size.height
                }
                CompositionLocalProvider(LocalDensity provides Density(DENSITY, fontScale = 2f)) {
                    large = rememberLabels(days, style).scores.first().size.height
                }
            }
        }
        compose.waitForIdle()

        assertEquals(normal, large)
    }
}
