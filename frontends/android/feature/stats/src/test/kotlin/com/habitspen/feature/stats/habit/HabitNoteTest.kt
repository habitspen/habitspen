package com.habitspen.feature.stats.habit

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.domain.limits.MAX_NOTE
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.stats.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The note box of the picked day (H-04). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class HabitNoteTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private fun typing(draft: String) {
        rule.compose.setContent {
            HpTheme {
                HabitPageContent(
                    state = samplePage(picked = SAMPLE_TODAY.minusDays(1), draft = draft),
                    onEvent = {},
                    actions = HabitPageActions(edit = {}, write = {}, editEntry = {}, openDay = {}, say = {}),
                    back = HabitBack(label = R.string.stats_back_stats, spoken = R.string.stats_back_to_stats, go = {}),
                )
            }
        }
        rule.compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Save note"))
    }

    @Test
    public fun `spaces alone are nothing to save on a day without a note`() {
        typing(draft = "   ")

        rule.compose.onNodeWithText("Save note").assertIsNotEnabled()
    }

    @Test
    public fun `typed words can be saved`() {
        typing(draft = "Two chapters")

        rule.compose.onNodeWithText("Save note").assertIsEnabled()
    }

    @Test
    public fun `a note stops at the limit every day's note has`() {
        onHabitPage {
            log(ago = 1)
            send(HabitPageEvent.PickDay(NOW.minusDays(1)))
            send(HabitPageEvent.EditNote)

            send(HabitPageEvent.TypeNote("a".repeat(MAX_NOTE + 20)))

            assertEquals(MAX_NOTE, shown.draft?.length)
        }
    }
}
