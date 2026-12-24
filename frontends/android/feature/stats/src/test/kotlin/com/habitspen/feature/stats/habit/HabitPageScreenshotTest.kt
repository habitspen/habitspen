package com.habitspen.feature.stats.habit

import androidx.compose.runtime.Composable
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.stats.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A window tall enough to hold the whole page. */
private const val WHOLE_PAGE = 2_200

@Composable
private fun Page(state: HabitPageUiState) {
    HabitPageContent(
        state = state,
        onEvent = {},
        actions = HabitPageActions(edit = {}, write = {}, editEntry = {}, openDay = {}, say = {}),
        back = HabitBack(label = R.string.stats_back_stats, spoken = R.string.stats_back_to_stats, go = {}),
    )
}

/** Pictures of the Habit page's top in every theme (`stage-b.md §8`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class HabitPageScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    @Test
    public fun top() {
        rule.captureMatrix(baseName = "c8_habit") { Page(samplePage()) }
    }

    @Test
    public fun deleted() {
        rule.capture(name = "c8_habit_deleted") { Page(HabitPageUiState.Deleted) }
    }
}

/** The whole page in one picture, with a note being typed for yesterday. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class HabitPageWholeScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule(windowHeightDp = WHOLE_PAGE)

    @Test
    public fun whole() {
        val state = samplePage(picked = SAMPLE_TODAY.minusDays(1), draft = "Two chapters")
        rule.capture(name = "c8_habit_whole") { Page(state) }
    }
}
