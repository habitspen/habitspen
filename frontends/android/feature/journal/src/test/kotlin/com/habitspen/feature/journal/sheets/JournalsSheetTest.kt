package com.habitspen.feature.journal.sheets

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.JournalId
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.journal.tab.EditorQuestion
import com.habitspen.feature.journal.tab.JournalEvent
import com.habitspen.feature.journal.tab.JournalSheet
import com.habitspen.feature.journal.tab.JournalUiState
import com.habitspen.feature.journal.tab.journalChoices
import com.habitspen.feature.journal.tab.journalEditor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Journals sheet and what the editor asks (J-01). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class JournalsSheetTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val compose: ComposeContentTestRule get() = rule.compose
    private val events = mutableListOf<JournalEvent>()
    private var state by mutableStateOf(JournalUiState())

    private fun show(sheet: JournalSheet) {
        state = JournalUiState(sheet = sheet)
        compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                JournalSheets(state = state, onEvent = { events += it }, links = SheetLinks({}, {}))
            }
        }
        compose.waitForIdle()
    }

    @Test
    public fun aRowSaysItsCountPicksAndIsEdited() {
        show(JournalSheet.Journals(journalChoices))
        compose.onNodeWithContentDescription("Work, 1 entry").assertIsSelected()
        compose.onNodeWithContentDescription("All journals, 13 entries").performClick()
        compose.onNodeWithContentDescription("Edit Work").performClick()
        compose.onNodeWithText("New journal").performClick()

        assertEquals(
            listOf(
                JournalEvent.PickJournal(null),
                JournalEvent.OpenEditor(JournalId("work")),
                JournalEvent.OpenEditor(null),
            ),
            events,
        )
    }

    @Test
    public fun aRowStandsAsHighAsInTodaysApp() {
        show(JournalSheet.Journals(journalChoices))

        // 56 dp of row inside its 1 dp edge on each side, and 8 dp to the next.
        val all = compose.onNodeWithContentDescription("All journals, 13 entries").getUnclippedBoundsInRoot()
        val main = compose.onNodeWithContentDescription("Journal, 12 entries").getUnclippedBoundsInRoot()
        assertEquals(58f + 8f, (main.top - all.top).value, 0.5f)
    }

    @Test
    public fun theMainJournalHasNoDelete() {
        show(JournalSheet.Editor(journalEditor.copy(isMain = true)))

        compose.onNodeWithText("Your main journal can be renamed but not deleted.").assertExists()
        compose.onNodeWithText("Delete journal").assertDoesNotExist()
    }

    @Test
    public fun deletingAsksWithTheNumberOfEntries() {
        show(JournalSheet.Editor(journalEditor))
        compose.onNodeWithText("Delete journal").performClick()
        assertEquals(listOf<JournalEvent>(JournalEvent.EditorAskDelete), events)

        state = JournalUiState(sheet = JournalSheet.Editor(journalEditor.copy(question = EditorQuestion.DELETE)))
        compose.waitForIdle()
        compose.onNodeWithText("Delete 'Work' and its 1 entry?").assertExists()
        compose.onNodeWithText("Delete").performClick()

        assertEquals(JournalEvent.EditorDelete, events.last())
    }
}
