package com.habitspen.feature.today

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.HabitId
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.today.menu.CreateMenu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val HOLD_MS = 700L
private const val STEPS = 6

/**
 * What a finger does on Today (T-01, T-03, T-04, T-05, T-07, T-10, T-12, T-13, T-16, T-17;
 * `today_view_test.dart`, `today_parts_test.dart`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1200dp-xhdpi")
public class TodayScreenTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule(windowHeightDp = 1200)

    private val compose: ComposeContentTestRule get() = rule.compose
    private val events = mutableListOf<TodayEvent>()
    private val opened = mutableListOf<String>()
    private var state by mutableStateOf(emptyToday(DAY))

    private val parts = emptyToday(DAY).copy(
        grid = TodayTiles(
            tiles = listOf(
                tileOf("Alpha"),
                tileOf("Delta", value = 100),
                tileOf("Bravo"),
                tileOf("Echo", value = 100),
                tileOf("Charlie"),
            ),
        ),
    )

    private fun show(first: TodayUiState, motion: MotionLevel = MotionLevel.NONE) {
        state = first
        compose.setContent {
            HpTheme(motion = HpMotion(motion), haptics = HpHaptics(enabled = false) {}) {
                TodayScreen(
                    state = state,
                    onEvent = { events += it },
                    navigation = TodayNavigation(
                        onOpenHabit = { opened += it.value },
                        onNewHabit = { opened += "new habit" },
                        onEditRoutine = { opened += it.value },
                        onWrite = { opened += "write" },
                    ),
                    navigationInset = 0.dp,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun change(to: TodayUiState) {
        state = to
        compose.waitForIdle()
    }

    private fun top(node: SemanticsNodeInteraction): Float = node.getUnclippedBoundsInRoot().top.value

    private fun tile(name: String): SemanticsNodeInteraction = compose.onNodeWithText(name)

    @Test
    public fun completedTilesStandUnderTheirHeadingWithoutACount() {
        show(parts)
        val heading = top(tile("Completed"))

        assertTrue(listOf("Alpha", "Bravo", "Charlie").all { top(tile(it)) < heading })
        assertTrue(listOf("Delta", "Echo").all { top(tile(it)) > heading })
        compose.onAllNodesWithText("Incomplete").assertCountEquals(0)

        tile("Completed").performClick()
        assertEquals(listOf<TodayEvent>(TodayEvent.FoldCompleted), events)
        change(parts.copy(grid = parts.grid.copy(completedFolded = true)))
        compose.onAllNodesWithText("Delta").assertCountEquals(0)
        tile("Completed").assertIsDisplayed()
    }

    @Test
    public fun aCircleTicksAndAnIconOpens() {
        show(parts)

        compose.onNodeWithContentDescription("Alpha").performClick()
        compose.onNodeWithContentDescription("Open Bravo").performClick()

        assertEquals(listOf<TodayEvent>(TodayEvent.Tick(HabitId("Alpha"), celebrate = false)), events)
        assertEquals(listOf("Bravo"), opened)
    }

    @Test
    public fun editLayoutMovesNothingAndSwapsTheButtons() {
        show(parts)
        val names = listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo", "Completed")
        val before = names.map { tile(it).getUnclippedBoundsInRoot() }

        compose.onNodeWithText("Edit layout").performClick()
        assertEquals(listOf<TodayEvent>(TodayEvent.EnterEditLayout), events)
        change(parts.copy(mode = TodayMode.EDITING))

        compose.onAllNodesWithText("Edit layout").assertCountEquals(0)
        compose.onNodeWithContentDescription("Make Alpha wide").performClick()
        compose.onNodeWithContentDescription("Done editing layout").performClick()
        assertEquals(listOf(TodayEvent.Resize(HabitId("Alpha")), TodayEvent.LeaveModes), events.drop(1))
        assertEquals(before.last(), tile("Completed").getUnclippedBoundsInRoot())
    }

    @Test
    @Config(fontScale = 2f)
    public fun theEditLayoutPillStaysLowWithLargeText() {
        show(parts)

        // Today's app: tight lines and nothing above or below, so twice the text still fits the 48 dp of its touch.
        compose.onNodeWithText("Edit layout").assertHeightIsEqualTo(48.dp)
    }

    @Test
    public fun talkBackMovesATileOnlyInsideItsPart() {
        show(parts.copy(mode = TodayMode.EDITING))
        val actions = { name: String ->
            compose.onNodeWithContentDescription("$name, hold and drag to reorder")
                .fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        }

        assertEquals(listOf("Move Delta later"), actions("Delta").map { it.label })
        assertEquals(listOf("Move Charlie earlier"), actions("Charlie").map { it.label })

        compose.runOnIdle { actions("Bravo").last().action() }
        assertEquals(listOf<TodayEvent>(TodayEvent.Step(HabitId("Bravo"), by = 1)), events)
    }

    @Test
    public fun holdingATileAndDraggingItMovesIt() {
        show(parts.copy(mode = TodayMode.EDITING))

        dragAlphaOverBravo()

        assertEquals(listOf("Delta", "Bravo", "Alpha", "Echo", "Charlie"), arranged())
    }

    @Test
    public fun aTileGoesBackWhenItsNewPlaceCouldNotBeSaved() {
        val editing = parts.copy(mode = TodayMode.EDITING)
        show(editing)
        val before = handle("Alpha").getUnclippedBoundsInRoot()
        dragAlphaOverBravo()
        assertTrue("it stays where it was dropped", handle("Alpha").getUnclippedBoundsInRoot().left > before.left)

        change(editing.copy(notice = Noticed(id = 1, notice = TodayNotice.Failed(storageFull = true))))

        assertEquals(before, handle("Alpha").getUnclippedBoundsInRoot())
    }

    private fun handle(name: String) = compose.onNodeWithContentDescription("$name, hold and drag to reorder")

    private fun dragAlphaOverBravo() {
        val a = handle("Alpha").getUnclippedBoundsInRoot()
        val b = handle("Bravo").getUnclippedBoundsInRoot()
        handle("Alpha").performTouchInput {
            val step = Offset(x = (b.left - a.left).toPx() / STEPS, y = 0f)
            down(topLeft + Offset(x = 20f, y = 20f))
            advanceEventTime(HOLD_MS)
            repeat(STEPS) { moveBy(step, delayMillis = 200) }
            up()
        }
        compose.waitForIdle()
    }

    @Test
    public fun aQuickSwipeOverATileMovesNothing() {
        show(parts.copy(mode = TodayMode.EDITING))

        compose.onNodeWithContentDescription("Alpha, hold and drag to reorder").performTouchInput {
            down(center)
            repeat(STEPS) { moveBy(Offset(x = 30f, y = 0f), delayMillis = 10) }
            up()
        }

        assertEquals(emptyList<TodayEvent>(), events)
    }

    @Test
    public fun holdingATileStartsEditLayout() {
        show(parts)

        tile("Alpha").performTouchInput {
            down(center)
            advanceEventTime(HOLD_MS)
            move()
            up()
        }
        compose.waitForIdle()

        assertEquals(TodayEvent.EnterEditLayout, events.first())
    }

    private fun arranged(): List<String> = (events.last() as TodayEvent.Arrange).order.map { it.value }

    @Test
    public fun theCalendarBrowsesMonthsAndPicksDays() {
        show(parts)

        compose.onNodeWithContentDescription("Open month calendar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("December 2026").assertIsDisplayed()
        compose.onNodeWithContentDescription("Next month").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("January 2027").assertIsDisplayed()
        compose.onNodeWithContentDescription("Previous month").performClick()
        compose.waitForIdle()

        compose.onAllNodesWithText("December 2026").onFirst().assertIsDisplayed()
        compose.onNodeWithContentDescription("Close month calendar").assertIsDisplayed()
    }

    @Test
    public fun anotherDayShowsTheWayBack() {
        show(parts)
        compose.onAllNodesWithContentDescription("Back to today").assertCountEquals(0)

        change(parts.copy(day = DAY.minusDays(1)))
        compose.onNodeWithContentDescription("Back to today").performClick()

        assertEquals(listOf<TodayEvent>(TodayEvent.BackToToday), events)
    }

    @Test
    public fun aDayToComeIsAPreview() {
        show(todaySample(day = DAY.plusDays(1)))

        compose.onNodeWithText("Future days are view-only previews.").assertIsDisplayed()
        compose.onNodeWithText("Completed").assertDoesNotExist()
        compose.onNodeWithText("Write about today").assertDoesNotExist()
        compose.onNodeWithContentDescription("Morning run").assertIsNotEnabled()
    }

    @Test
    public fun aRoutineCardOpensAndItsRowsTick() {
        val sample = todaySample()
        show(sample)
        val row = "Drink water, not done"
        compose.onAllNodesWithContentDescription(row).assertCountEquals(0)

        val header = hasContentDescription("Midday reset, ", substring = true) and
            hasContentDescription(", tap to open", substring = true)
        compose.onNode(header).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(row).performClick()

        val water = sample.grid.tiles.single { it.tile.name == "Drink water" }.id
        assertEquals(TodayEvent.Tick(water, celebrate = false), events.last())
    }

    @Test
    public fun anEmptyDayOffersAHabitAndAJournalEntry() {
        show(emptyToday(DAY).copy(empty = TodayEmpty.NO_HABITS))

        compose.onNodeWithText("No habits yet — add your first habit").assertIsDisplayed()
        compose.onNodeWithText("Create habit").performClick()
        compose.onAllNodesWithText("Write about today").onLast().performScrollTo().performClick()

        assertEquals(listOf("new habit", "write"), opened)
    }

    @Test
    public fun theCreateMenuHasARoutineAndAHabit() {
        val chosen = mutableListOf<String>()
        compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                CreateMenu(
                    isOpen = true,
                    onClose = { chosen += "close" },
                    onNewRoutine = { chosen += "routine" },
                    onNewHabit = { chosen += "habit" },
                    bottomInset = 0.dp,
                )
            }
        }

        compose.onNodeWithContentDescription("Routine, Habits for a time of day").performClick()
        compose.onNodeWithContentDescription("Habit, Something to do or avoid").performClick()
        compose.onAllNodesWithContentDescription("Close create menu").onFirst().performClick()

        assertEquals(listOf("routine", "habit", "close"), chosen)
    }

    @Test
    public fun theRingSaysTheScore() {
        show(parts.copy(score = DayScore(score = 100.0, perfect = true, streak = 3)))

        val spoken = compose.onNodeWithContentDescription("Daily score 100 percent", substring = true)
            .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()

        assertEquals("Daily score 100 percent, perfect day, 3-day streak", spoken)
    }
}
