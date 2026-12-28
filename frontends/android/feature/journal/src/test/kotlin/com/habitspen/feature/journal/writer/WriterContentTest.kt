package com.habitspen.feature.journal.writer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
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

    /** J-05: Cancel and Add each have their side of the header, and the pill is no taller than today's. */
    @Test
    public fun cancelAndAddFillTheirSidesAndTheFieldsStandApart() {
        show(newEntry)
        val side = (360f - 26f) * 0.28f

        val cancel = compose.onNodeWithText("Cancel").getUnclippedBoundsInRoot()
        val add = compose.onNodeWithText("Add").getUnclippedBoundsInRoot()
        val pill = compose.onNodeWithTag(SAVE_PILL, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val date = compose.onNodeWithContentDescription("Entry date", substring = true).getUnclippedBoundsInRoot()
        val title = compose.onAllNodes(hasSetTextAction())[0].getUnclippedBoundsInRoot()
        val body = compose.onAllNodes(hasSetTextAction())[1].getUnclippedBoundsInRoot()

        assertEquals(side, cancel.width.value, 1f)
        assertEquals(side, add.width.value, 1f)
        assertEquals(42f, pill.height.value, 0.5f)
        assertEquals(side, pill.width.value, 1f)
        assertEquals(10f, (title.top - date.bottom).value, 0.6f)
        assertEquals(14f, (body.top - title.bottom).value, 0.6f)
    }

    @Test
    public fun theChipsOfAPanelStandAsFarApartAsInTodaysApp() {
        show(newEntry.copy(panel = WriterPanel.MORE))

        val panel = compose.onNodeWithTag(CHIP_PANEL).getUnclippedBoundsInRoot()
        val first = compose.onNodeWithText("Mood").getUnclippedBoundsInRoot()
        val wrapped = compose.onNodeWithContentDescription("Insert hashtag").getUnclippedBoundsInRoot()

        // A chip takes 48; 12 above the first row, 8 between rows, 14 under the last.
        assertEquals(12f, (first.top - panel.top).value, 0.6f)
        assertEquals(56f, (wrapped.top - first.top).value, 0.6f)
        assertEquals(14f, (panel.bottom - wrapped.bottom).value, 0.6f)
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

    /** Today's app gives its text fields its toolkit's wider spacing, 0.5 where a style names none. */
    @Test
    public fun theFieldsHaveTheSpacingOfTodaysFields() {
        show(newEntry.copy(promptsSheet = ownPrompts))

        val fields = compose.onAllNodes(hasSetTextAction())
        val hint = compose.onNodeWithText("Type #tag", substring = true, useUnmergedTree = true)

        // The title has its own, the text and the field for a new prompt have the toolkit's.
        assertEquals(listOf(-0.4f, 0.5f, 0.5f), (0..2).map { fields[it].spacing() }.sorted())
        assertEquals(0.5f, hint.spacing())
    }

    /** The largest display size leaves a phone 320 dp wide: **Cancel** shrinks there, it is never cut. */
    @Test
    public fun cancelStaysWholeOnTheNarrowestPhoneAtLargeText() {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density = density, fontScale = 2f)) {
                HpTheme { Box(Modifier.width(320.dp)) { WriterContent(state = newEntry, onEvent = {}) } }
            }
        }
        val found = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Cancel", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(found) }

        assertEquals("Cancel".length, found.single().getLineEnd(0, visibleEnd = true))
    }

    private fun SemanticsNodeInteraction.spacing(): Float {
        val found = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(found)
        return found.single().layoutInput.style.letterSpacing.value
    }
}
