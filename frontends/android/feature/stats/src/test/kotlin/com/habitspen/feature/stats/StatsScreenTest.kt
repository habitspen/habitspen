package com.habitspen.feature.stats

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.core.testingandroid.letterSpacing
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
    public fun `a tile's words stand inside its border, as today's app's do`() {
        show(sampleState())

        fun left(label: String) = rule.compose.onNodeWithText(label, useUnmergedTree = true)
            .getUnclippedBoundsInRoot().left.value

        // 18 to the page's edge, 16 inside the tile and, where it has one, 1 for the border.
        assertEquals(35f, left("30-day average"), 0.1f)
        // The dark tile has no border.
        assertEquals(34f, left("Today"), 0.1f)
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
    public fun `the month stands above its hint as today's app sets them`() {
        show(sampleState())
        scrollTo("Previous month")

        val name = rule.compose.onNodeWithText("November 2026", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val hint = rule.compose.onNodeWithText("Tap a day to open it", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        // A line of 18 × 1.43 for the name, then 2 more (`stats_charts.dart`).
        assertEquals(27.7f, (hint.top - name.top).value, 1f)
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

    @Test
    public fun `its headings are drawn as tight as today's app draws them`() {
        show(sampleState())

        for (heading in listOf("Trends", "Daily score", "Completion by habit", "Mood & Journal")) {
            val text = hasText(heading, substring = true) and hasClickAction().not()
            rule.compose.onNode(hasScrollToNodeAction()).performScrollToNode(text)

            assertEquals(heading, -0.3f, rule.compose.onAllNodes(text, useUnmergedTree = true)[0].letterSpacing())
        }
    }

    @Test
    public fun `the card of habits ends as close under its last line as today's app's`() {
        show(sampleState().copy(completion = sampleRows().take(1)))
        val heading = hasText("Mood & Journal", substring = true) and hasClickAction().not()
        rule.compose.onNode(hasScrollToNodeAction()).performScrollToNode(heading)

        val row = rule.compose.onNodeWithContentDescription("Open habit", substring = true).getUnclippedBoundsInRoot()
        val next = rule.compose.onAllNodes(heading, useUnmergedTree = true)[0].getUnclippedBoundsInRoot()

        // 12 to the card's foot and its border, 16 between the cards, the next border and its 18.
        assertEquals(12f + 1f + 16f + 1f + 18f, (next.top - row.bottom).value, 0.6f)
    }

    @Test
    public fun `the moods stand as far apart as in today's app`() {
        show(sampleState())
        val great = hasText("Great") and hasClickAction().not()
        rule.compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Rough"))

        val first = rule.compose.onAllNodes(great, useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
        val second = rule.compose.onAllNodesWithText("Good", useUnmergedTree = true)[0].getUnclippedBoundsInRoot()

        // Today's divider takes 20 with its line: a chip of 26, 8, the bar of 8, then those 20.
        assertEquals(26f + 8f + 8f + 20f, (second.top - first.top).value, 0.6f)
    }

    @Test
    public fun `a card's heading stands inside its border, as today's app's does`() {
        show(sampleState())

        // 18 to the page's edge, 16 inside the card and 1 for its border; the chart's heading 2 more.
        val places = listOf("Daily score" to 37f, "Completion by habit" to 35f, "Mood & Journal" to 35f)
        for ((heading, expected) in places) {
            val text = hasText(heading, substring = true) and hasClickAction().not()
            rule.compose.onNode(hasScrollToNodeAction()).performScrollToNode(text)

            val left = rule.compose.onAllNodes(text, useUnmergedTree = true)[0].getUnclippedBoundsInRoot().left.value
            assertEquals(heading, expected, left, 0.1f)
        }
    }
}
