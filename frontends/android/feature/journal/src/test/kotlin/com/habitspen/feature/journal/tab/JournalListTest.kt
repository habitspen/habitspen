package com.habitspen.feature.journal.tab

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.journal.TODAY
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val ENTRIES = 30

/** What a finger does on the list (J-03, `journal_screen_test.dart`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class JournalListTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val compose: ComposeContentTestRule get() = rule.compose
    private val events = mutableListOf<JournalEvent>()
    private val opened = mutableListOf<String>()
    private var state by mutableStateOf(journalSample)
    private val actions = JournalActions(onWrite = { opened += "write" })

    private fun show(first: JournalUiState) {
        state = first
        compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                JournalContent(state = state, onEvent = { events += it }, actions = actions, bottomInset = 0.dp)
            }
        }
        compose.waitForIdle()
    }

    private fun tap(description: String) {
        compose.onNodeWithContentDescription(description).performClick()
        compose.waitForIdle()
    }

    private fun scrollTo(index: Int) {
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(index)
        compose.waitForIdle()
    }

    /** J-03. */
    @Test
    public fun aRowOpensItsEntryAndThePenWrites() {
        show(journalSample)
        compose.onNodeWithText("80% · 4 of 5 done").assertExists()
        compose.onNodeWithText("All journals · 3 entries").assertExists()

        compose.onNodeWithText("A good morning").performClick()
        tap("New journal entry")

        assertEquals(listOf("write"), opened)
        assertEquals(listOf<JournalEvent>(JournalEvent.OpenEntry(JournalEntryId("a"))), events)
    }

    /** J-01, J-02. */
    @Test
    public fun theHeaderOpensTheJournalsTheSearchAndTheFilter() {
        show(journalSample)

        tap("All journals. Tap to switch journal")
        tap("Search entries")
        tap("Filter entries")

        assertEquals(
            listOf(JournalEvent.OpenJournals, JournalEvent.OpenSearch, JournalEvent.OpenFilter),
            events,
        )
    }

    /** J-03: past the tenth entry the button shows, and points the way the list was moving. */
    @Test
    public fun theJumpButtonShowsPastTenEntriesAndGoesBothWays() {
        show(longJournal(ENTRIES))
        compose.onNodeWithContentDescription("Scroll to bottom").assertDoesNotExist()
        compose.onNodeWithContentDescription("Scroll to top").assertDoesNotExist()

        // The day's header and fifteen rows are above.
        scrollTo(16)
        tap("Scroll to bottom")
        compose.onNodeWithText("Entry $ENTRIES").assertExists()
        tap("Scroll to top")

        compose.onNodeWithText("Entry 1").assertExists()
    }

    /** J-03: the list would hold on to the row it showed, with the new day hidden above it. */
    @Test
    public fun atTheTopANewDayComesIntoView() {
        show(longJournal(ENTRIES))

        state = withNewDay(state)
        compose.waitForIdle()

        compose.onNodeWithText("Tomorrow").assertIsDisplayed()
    }

    /** J-03. */
    @Test
    public fun furtherDownANewDayMovesNothing() {
        show(longJournal(ENTRIES))
        scrollTo(16)
        compose.onNodeWithText("Entry 16").assertIsDisplayed()

        state = withNewDay(state)
        compose.waitForIdle()

        compose.onNodeWithText("Entry 16").assertIsDisplayed()
    }

    private fun withNewDay(before: JournalUiState): JournalUiState {
        val written = card("new", preview = "Just written")
        val day = JournalDay(day = TODAY.plusDays(1), label = "Tomorrow", done = null, entries = listOf(written))
        return before.copy(days = listOf(day) + before.days)
    }

    /** J-03. */
    @Test
    public fun tenEntriesGetNoJumpButton() {
        show(longJournal(10))

        scrollTo(9)

        compose.onNodeWithContentDescription("Scroll to bottom").assertDoesNotExist()
        compose.onNodeWithContentDescription("Scroll to top").assertDoesNotExist()
    }

    /** J-02. */
    @Test
    public fun theEmptyListOffersToWriteOrToClear() {
        show(JournalUiState(isReading = false, emptiness = Emptiness.NO_ENTRIES))
        compose.onNodeWithText("Your journal is empty").assertExists()
        compose.onNodeWithText("New entry").performClick()
        assertEquals(listOf("write"), opened)

        state = JournalUiState(isReading = false, emptiness = Emptiness.NO_MATCHES)
        compose.waitForIdle()
        compose.onNodeWithText("Clear filters").performClick()

        assertEquals(listOf<JournalEvent>(JournalEvent.ClearAll), events)
    }

    /** Spec §1: until the entries are read there is the header and no text. */
    @Test
    public fun whileReadingThereIsNoCountAndNoButton() {
        show(JournalUiState())

        compose.onNodeWithText("Your journal is empty").assertDoesNotExist()
        compose.onNodeWithContentDescription("New journal entry").assertDoesNotExist()
    }
}
