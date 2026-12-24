package com.habitspen.feature.stats

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A window tall enough to hold the whole tab. */
private const val WHOLE_TAB = 2_000

/** Pictures of the Stats tab: its top in every theme, and the whole of it (`stage-b.md §8`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class StatsScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    @Composable
    private fun Tab(state: StatsUiState) {
        StatsContent(state = state, actions = StatsActions({}, {}, {}, {}), bottomInset = 0.dp)
    }

    @Test
    public fun top() {
        rule.captureMatrix(baseName = "c7_stats") { Tab(sampleState()) }
    }

    @Test
    public fun empty() {
        rule.capture(name = "c7_stats_empty") { Tab(StatsUiState.Empty(TODAY)) }
    }
}

/** The whole tab in one picture, with a picked day. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class StatsWholeScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule(windowHeightDp = WHOLE_TAB)

    @Test
    public fun whole() {
        rule.capture(name = "c7_stats_whole") {
            val state = sampleState(picked = TODAY.minusDays(1))
            StatsContent(state = state, actions = StatsActions({}, {}, {}, {}), bottomInset = 0.dp)
        }
    }
}
