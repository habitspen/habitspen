package com.habitspen.feature.stats.habit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.stats.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

private val CARD_INSIDE = 280.dp
private val TWO_LARGE_LINES = 60.dp

/** What the Habit page says and does (H-01..H-05). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class HabitPageScreenTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<HabitPageEvent>()
    private val opened = mutableListOf<LocalDate>()
    private var edits = 0
    private var backs = 0

    private fun show(state: HabitPageUiState) {
        rule.compose.setContent {
            HpTheme {
                HabitPageContent(
                    state = state,
                    onEvent = { events += it },
                    actions = HabitPageActions(
                        edit = { edits++ },
                        write = {},
                        editEntry = {},
                        openDay = { opened += it },
                        say = {},
                    ),
                    back = HabitBack(
                        label = R.string.stats_back_tiles,
                        spoken = R.string.stats_back_to_tiles,
                        go = { backs++ },
                    ),
                )
            }
        }
    }

    private fun scrollTo(text: String) {
        rule.compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = true))
    }

    @Test
    public fun `the way back and Edit are at the top`() {
        show(samplePage())

        rule.compose.onNodeWithContentDescription("Back to tiles").performClick()
        rule.compose.onNodeWithText("Edit").performClick()

        assertEquals(1, backs)
        assertEquals(1, edits)
    }

    @Test
    public fun `the tiles say their number`() {
        show(samplePage())

        rule.compose.onNodeWithContentDescription("Current streak: 5 days, Running now").assertExists()
        rule.compose.onNodeWithContentDescription("Best streak: 12 days, All-time best").assertExists()
    }

    @Test
    public fun `a logged day can be noted and opened`() {
        show(samplePage(picked = SAMPLE_TODAY.minusDays(1)))
        scrollTo("Open day")

        rule.compose.onNodeWithText("Open day").performClick()
        scrollTo("Add note")
        rule.compose.onNodeWithText("Add note").performClick()

        assertEquals(listOf(SAMPLE_TODAY.minusDays(1)), opened)
        assertEquals(listOf<HabitPageEvent>(HabitPageEvent.EditNote), events)
    }

    @Test
    public fun `a note can be saved once it differs`() {
        show(samplePage(picked = SAMPLE_TODAY.minusDays(1), draft = "Two chapters"))
        scrollTo("Save note")

        rule.compose.onNodeWithText("Save note").performClick()

        assertEquals(listOf<HabitPageEvent>(HabitPageEvent.SaveNote), events)
    }

    @Test
    public fun `the note's field is ready to type in`() {
        show(samplePage(picked = SAMPLE_TODAY.minusDays(1), draft = "Two chapters"))
        scrollTo("Two chapters")
        rule.compose.waitForIdle()

        rule.compose.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test
    public fun `with large text the calendar's legend wraps`() {
        rule.compose.setContent {
            HpTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                    Box(Modifier.width(CARD_INSIDE).testTag("legend")) { Legend(isPercent = false) }
                }
            }
        }

        rule.compose.onNodeWithTag("legend").assertHeightIsAtLeast(TWO_LARGE_LINES)
    }

    @Test
    public fun `an archived habit offers to be restored`() {
        show(samplePage(archivedOn = SAMPLE_TODAY.minusDays(20)))

        rule.compose.onNodeWithText("Archived on 5 November 2026. Its history still counts.").assertExists()
        rule.compose.onNodeWithContentDescription("Restore Read").performClick()

        assertEquals(listOf<HabitPageEvent>(HabitPageEvent.Restore), events)
    }

    @Test
    public fun `a note in the list opens its day`() {
        show(samplePage())
        rule.compose.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasContentDescription("Nov: A good chapter", substring = true))

        rule.compose.onNodeWithContentDescription("Nov: A good chapter", substring = true).performClick()

        assertEquals(listOf<HabitPageEvent>(HabitPageEvent.ShowDay(SAMPLE_TODAY.minusDays(1))), events)
    }

    @Test
    public fun `a deleted habit says so and offers the way back`() {
        show(HabitPageUiState.Deleted)

        rule.compose.onNodeWithText("This habit was deleted").assertExists()
        rule.compose.onNodeWithText("Back").performClick()

        assertEquals(1, backs)
    }
}
