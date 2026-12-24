package com.habitspen.feature.journal.writer

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the writer's controls report (J-05). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class WriterContentTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val compose: ComposeContentTestRule get() = rule.compose
    private val events = mutableListOf<WriterEvent>()

    private fun show(state: WriterUiState) {
        compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                WriterContent(state = state, onEvent = { events += it })
            }
        }
        compose.waitForIdle()
    }

    private fun type(field: Int, text: String) {
        compose.onAllNodes(hasSetTextAction())[field].performTextInput(text)
        compose.waitForIdle()
    }

    @Test
    public fun theHeaderCancelsAddsAndOpensTheJournals() {
        show(newEntry)
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithContentDescription("Journal: My Journal. Tap to switch").performClick()
        compose.onNodeWithText("Add").performClick()

        assertEquals(
            listOf(WriterEvent.Cancel, WriterEvent.Toggle(WriterPanel.JOURNAL), WriterEvent.Save),
            events,
        )
    }

    @Test
    public fun typingReportsTheTitleAndTheStoredFormOfTheText() {
        show(newEntry)
        type(0, "Today")
        compose.onNodeWithContentDescription("Bold").performClick()
        type(1, "bold")
        compose.onNodeWithContentDescription("Bold").performClick()
        type(1, " plain")

        assertEquals(WriterEvent.Title("Today"), events.first())
        assertEquals(WriterEvent.Body("**bold** plain"), events.last())
    }

    // Reason: the key press of the Enter test.
    @OptIn(ExperimentalTestApi::class)
    @Test
    public fun aCorrectionSentBesideTheEnterKeyStaysAboveTheNewLine() {
        show(newEntry)
        type(1, "ok")
        compose.mainClock.autoAdvance = false

        compose.onAllNodes(hasSetTextAction())[1].performKeyInput { keyDown(Key.Enter) }
        compose.onAllNodes(hasSetTextAction())[1].performTextReplacement("OK")
        compose.onAllNodes(hasSetTextAction())[1].performKeyInput { keyUp(Key.Enter) }
        repeat(times = 3) { compose.mainClock.advanceTimeByFrame() }
        compose.waitForIdle()

        assertEquals(WriterEvent.Body("OK\n"), events.last())
    }

    @Test
    public fun theAttachedThingsAreRemovedByTheirChips() {
        show(fullEntry)
        compose.onNodeWithContentDescription("Remove Run").performClick()
        compose.onNodeWithContentDescription("Remove #morning").performClick()
        compose.onNodeWithContentDescription("Remove prompt").performClick()

        assertEquals(
            listOf(WriterEvent.PickLink(null), WriterEvent.RemoveTag("morning"), WriterEvent.RemovePrompt),
            events,
        )
    }
}
