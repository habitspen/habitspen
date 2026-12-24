package com.habitspen.feature.stats

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

private const val MANY = 300
private const val NEAR = 30

/** What the Stats tab says and does: tiles, calendar, chart and habit lines (S-01..S-04). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class StatsScreenTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<StatsEvent>()
    private val habits = mutableListOf<String>()
    private val days = mutableListOf<LocalDate>()
    private var managed = 0

    private fun show(state: StatsUiState) {
        rule.compose.setContent {
            HpTheme {
                StatsContent(
                    state = state,
                    actions = StatsActions(
                        event = { events += it },
                        openHabit = { habits += it },
                        openDay = { days += it },
                        manageHabits = { managed++ },
                    ),
                    bottomInset = 0.dp,
                )
            }
        }
    }

    private fun scrollTo(description: String) {
        rule.compose.onNode(hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasContentDescription(description, substring = true))
    }

    @Test
    public fun `the four tiles say their number and what it is`() {
        show(sampleState())

        for (spoken in listOf("Today: 80%, 4 of 5 done", "7-day average: 74%", "Longest streak: 12 days, Read")) {
            rule.compose.onNodeWithContentDescription(spoken).assertExists()
        }
        rule.compose.onNodeWithText("+5 pts vs prior 7 days", useUnmergedTree = true).assertExists()
    }

    @Test
    public fun `a day of the calendar says its score and can be picked`() {
        show(sampleState())
        val score = sampleTotals.getValue(TODAY).score?.toInt() ?: 0
        val day = "Today, 25 Nov (today, in progress): $score%, 4 of 5 done"
        scrollTo(day)

        rule.compose.onNodeWithContentDescription(day).performClick()

        assertEquals(listOf<StatsEvent>(StatsEvent.PickDay(TODAY)), events)
        rule.compose.onNodeWithContentDescription("Thu, 26 Nov: still to come").assertExists()
    }

    @Test
    public fun `the picked day is named with the way to it`() {
        show(sampleState(picked = TODAY.minusDays(1)))
        rule.compose.onNode(hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasText("Open day"))

        rule.compose.onNodeWithText("Open day").performClick()

        assertEquals(listOf(TODAY.minusDays(1)), days)
    }

    @Test
    public fun `a tap on the chart reads a day, a second one lets go`() {
        show(sampleState())
        val chart = "Daily score, last 30 days."
        scrollTo(chart)
        val node = rule.compose.onNodeWithContentDescription(chart, substring = true)

        node.performTouchInput { click(Offset(x = width - 1f, y = centerY)) }
        rule.compose.onNodeWithText("Yesterday, 24 Nov").assertExists()

        node.performTouchInput { click(Offset(x = width - 1f, y = centerY)) }
        rule.compose.onNodeWithText("Yesterday, 24 Nov").assertDoesNotExist()
    }

    @Test
    public fun `a screen reader steps through the days, the newest first`() {
        show(sampleState())
        val chart = "Daily score, last 30 days."
        scrollTo(chart)

        rule.compose.onNodeWithContentDescription(chart, substring = true)
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }

        rule.compose.onNodeWithText("Yesterday, 24 Nov").assertExists()
    }

    @Test
    public fun `a habit's line opens its page`() {
        show(sampleState())
        val spoken = "Water, 30-day average 65%, No streak · best 12. Open habit"
        scrollTo(spoken)

        rule.compose.onNodeWithContentDescription(spoken).performClick()

        assertEquals(listOf("b"), habits)
    }

    @Test
    public fun `with every habit archived there is the way to the habits`() {
        show(sampleState().copy(completion = emptyList()))
        rule.compose.onNode(hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasText("Manage habits"))

        rule.compose.onNodeWithText("Manage habits").performClick()

        assertEquals(1, managed)
    }

    @Test
    public fun `of hundreds of habits only the near lines are built`() {
        val rows = List(MANY) { sampleRows().first().copy(id = "$it", name = "Habit $it") }
        show(sampleState().copy(completion = rows))
        scrollTo("Habit 0,")

        val built = rule.compose.onAllNodesWithContentDescription("Open habit", substring = true)
            .fetchSemanticsNodes().size

        assertTrue("$built lines", built in 1..NEAR)
    }
}
