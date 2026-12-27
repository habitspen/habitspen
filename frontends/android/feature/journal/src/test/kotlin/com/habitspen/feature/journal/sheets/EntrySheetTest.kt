package com.habitspen.feature.journal.sheets

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.core.testingandroid.letterSpacing
import com.habitspen.feature.journal.TODAY
import com.habitspen.feature.journal.tab.EntryView
import com.habitspen.feature.journal.tab.LinkedName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LINES = 600
private const val MOST_BUILT = 80

private val link = JournalLink.ToHabit(HabitId("run"))

private val entry = EntryView(
    id = JournalEntryId("a"),
    day = TODAY,
    today = TODAY,
    title = "A slow start that turned out well",
    dayLabel = "Today, 23 Dec",
    time = "09:54",
    mood = Mood.GREAT,
    journalName = "Work",
    journalColor = PaletteColor.BLUE,
    prompt = "What went well today?",
    body = "Walked **before** work and *kept* the phone __away__. #calm\n- read ten pages\n- called home",
    link = LinkedName(link, "Run", ColorKey.ORANGE),
    tags = listOf("calm", "morning"),
    source = "Claude",
)

/** The entry's sheet and the day picker (J-04). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class EntrySheetTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val compose: ComposeContentTestRule get() = rule.compose
    private val heard = mutableListOf<String>()

    private val actions = EntryActions(
        onClose = { heard += "close" },
        onEdit = { heard += "edit" },
        onDelete = { heard += "delete" },
        onPickDay = { heard += "day" },
        onTag = { heard += "tag $it" },
        onLink = { heard += "link" },
    )

    /** Today's app gives *Close* a box 96 wide with the word in its middle, 12 from the sheet's edge. */
    @Test
    public fun closeStandsAsFarInAsInTodaysApp() {
        compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                EntryContent(entry = entry, actions = actions)
            }
        }

        val word = compose.onNodeWithText("Close", useUnmergedTree = true).getUnclippedBoundsInRoot()

        assertEquals(12f + 96f / 2, ((word.left + word.right) / 2).value, 1f)
    }

    @Test
    public fun itsControlsReportWhatWasTapped() {
        compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                EntryContent(entry = entry, actions = actions)
            }
        }
        compose.onNodeWithContentDescription("Edit entry").performClick()
        compose.onNodeWithContentDescription("Delete entry").performClick()
        compose.onNodeWithContentDescription("Entry date: Today, 23 Dec, 09:54. Tap to change date").performClick()
        compose.onNodeWithText("Close").performClick()

        assertEquals(listOf("edit", "delete", "day", "close"), heard)
    }

    /** The longest entry has hundreds of lines, and they may all be one paragraph. */
    @Test
    public fun onlyTheLinesNearTheScreenAreBuilt() {
        val long = entry.copy(body = (1..LINES).joinToString("\n") { "Line $it #calm" })
        compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                EntryContent(entry = long, actions = actions)
            }
        }

        val built = compose.onAllNodesWithContentDescription("Filter by tag calm").fetchSemanticsNodes().size
        assertTrue("$built tags built", built in 1..MOST_BUILT)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Added via Claude"))
        compose.onNodeWithText("Line $LINES #calm", substring = true).assertExists()
    }

    @Test
    public fun entryPictures() {
        rule.captureMatrix(baseName = "c5_entry") { EntryContent(entry = entry, actions = actions) }
    }

    @Test
    public fun dayPickerPicture() {
        rule.capture(name = "c5_day_picker") {
            DayPickerContent(selected = TODAY.minusDays(3), today = TODAY, onPick = {})
        }
    }

    @Test
    public fun theTitleIsDrawnAsTightAsTodaysAppDrawsIt() {
        compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                EntryContent(entry = entry, actions = actions)
            }
        }

        assertEquals(-0.5f, compose.onNodeWithText(entry.title).letterSpacing())
    }
}
