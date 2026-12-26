package com.habitspen.feature.tiles.tab

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val EARLY_MINUTE = 3 * 60 + 33

/** Taps, words and the drag handle of the tab and its sheets (TL-01 to TL-06, TL-08). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class TilesContentTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<TilesEvent>()
    private val edited = mutableListOf<String>()
    private val actions = TilesActions(
        onNewHabit = {},
        onNewRoutine = {},
        onEditHabit = { edited += it },
        onEditRoutine = { edited += it },
        onOpenHistory = {},
        onRefused = {},
    )

    private val sample = tilesSample()
    private val browsing = tilesContent(snapshot = sample, today = DAY, minute = NOON)
    private var state by mutableStateOf(browsing)

    private fun show() {
        rule.compose.setContent {
            HpTheme {
                TilesContent(state = state, onEvent = { events += it }, actions = actions, bottomInset = 0.dp)
                TilesSheets(state = state, onEvent = { events += it })
            }
        }
    }

    private fun named(description: String) = rule.compose.onNodeWithContentDescription(description)

    private fun written(text: String) = rule.compose.onNodeWithText(text)

    private fun id(name: String) = sample.habits.single { it.name == name }.id

    @Test
    public fun headerCountsTheHabitsAndThereAreTwoSegments() {
        show()

        written("Tiles.").assertExists()
        written("5 active habits").assertExists()
        named("Habits, 5").assertExists()
        named("Routines, 2").performClick()
        written("Tasks").assertDoesNotExist()
        assertEquals(listOf(TilesEvent.Show(TilesSegment.ROUTINES)), events)
    }

    @Test
    public fun theArchivedHeadingSaysWhetherItIsOpen() {
        show()
        named("Archived, 1").performScrollTo().assert(isIn("folded")).performClick()
        assertEquals(listOf<TilesEvent>(TilesEvent.ToggleArchived), events)

        state = browsing.copy(archivedOpen = true)
        named("Archived, 1").assert(isIn("expanded"))
    }

    private fun isIn(state: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)

    @Test
    public fun aRowOpensItsEditorAndInGroupModeSelects() {
        show()
        rule.compose.onNode(androidx.compose.ui.test.hasContentDescription("Edit Water.", substring = true))
            .performScrollTo().performClick()
        assertEquals(listOf(id("Water").value), edited)

        state = browsing.copy(mode = TilesMode.GROUPING, selected = setOf(id("Water"), id("Morning run")))
        written("Select habits to group").assertExists()
        named("Reorder habits").assertDoesNotExist()
        written("Move 2 to a group").performClick()
        assertEquals(listOf(TilesEvent.AskMove), events)
    }

    @Test
    public fun aChipTicksAndTheNextRoutineCountsDown() {
        state = tilesContent(snapshot = sample, today = DAY, minute = EARLY_MINUTE)
        show()

        written("Starts in 3 h 27 min").assertExists()
        named("Read 20 pages, not done").performScrollTo().performClick()
        assertEquals(listOf(TilesEvent.Tick(id("Read 20 pages"))), events)
    }

    @Test
    public fun reorderStepsWithArrowsAndDragsByTheHandle() {
        state = browsing.copy(mode = TilesMode.REORDERING)
        show()

        written("Drag a habit or a group, or use the arrows. Today follows this order.").assertExists()
        named("Move the group Later up").performScrollTo().performClick()
        val later = sample.groups.single { it.name == "Later" }.id
        assertEquals(listOf(TilesEvent.StepGroup(later, -1)), events)

        events.clear()
        named("Drag Morning run").performScrollTo().performTouchInput {
            swipeDown(startY = centerY, endY = centerY + 90.dp.toPx(), durationMillis = 300)
        }
        rule.compose.waitForIdle()
        assertEquals(listOf(TilesEvent.DropRow(key = habitKey(id("Morning run")), to = 1)), events)
    }

    @Test
    public fun completedCannotNameAGroup() {
        state = browsing.copy(sheet = TilesSheet.NewGroup(sample.groups))
        show()

        rule.compose.onNode(hasSetTextAction()).performTextInput("completed")
        written("Create").performClick()
        written("\"Completed\" is used for done habits on Today. Choose another name.").assertExists()
        assertEquals(emptyList<TilesEvent>(), events)

        rule.compose.onNode(hasSetTextAction()).performTextReplacement("Body")
        written("Create").performClick()
        assertEquals(listOf(TilesEvent.CreateGroup("Body")), events)
    }

    @Test
    public fun deletingAGroupAsksAndSaysTheHabitsStay() {
        val health = sample.groups.first()
        state = browsing.copy(sheet = TilesSheet.EditGroup(health, 2, sample.groups, confirmDelete = true))
        show()

        written("Delete the group Health?").assertExists()
        written("Its 2 habits stay, without a group.").assertExists()
        written("Keep it").performClick()
        assertEquals(listOf(TilesEvent.KeepGroup), events)
    }
}
