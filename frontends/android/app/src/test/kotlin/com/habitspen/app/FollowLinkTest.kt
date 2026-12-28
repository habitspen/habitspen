package com.habitspen.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OPEN_READ = "Open Read"
private const val BACK = "Back to today"
private const val PAGE = "Edit"
private const val TODAY_TAB = "Today, tab 1 of 5"

/** A tapped notification closes what is open and shows its habit over Today (SH-15, stage-d.md §5). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1200dp-xhdpi")
public class FollowLinkTest {

    @get:Rule
    public val compose = createComposeRule()

    private val phone = AppPhone()
    private var link: AppLink.Reminder? by mutableStateOf(null)
    private var habit: String? by mutableStateOf(null)
    private var followed = 0

    @After
    public fun close() {
        phone.close()
    }

    private fun show() {
        val features = phone.features()
        compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                HomeNavHost(
                    onEvent = {
                        if (it == AppEvent.LinkFollowed) {
                            followed++
                            link = null
                        }
                    },
                    features = features,
                    onBarShown = {},
                    link = link,
                    linkHabit = habit,
                )
            }
        }
        compose.waitForDescription(OPEN_READ)
    }

    private fun tapReminderOf(name: String) {
        compose.runOnIdle {
            habit = phone.habits.getValue(name)
            link = AppLink.Reminder.OfHabit(phone.habits.getValue(name))
        }
        compose.waitForIdle()
    }

    /** The page of [name] is on top, with the way back to Today, and nothing else is open. */
    private fun assertPageOf(name: String) {
        compose.waitForDescription(name)
        compose.waitForDescription(BACK)
        compose.waitForWords(PAGE)
        compose.onNodeWithContentDescription(name).assertExists()
        assertEquals(1, followed)
    }

    @Test
    public fun `from Home it opens the habit's page`() {
        show()

        tapReminderOf("Walk")

        assertPageOf("Walk")
        compose.onNodeWithContentDescription(BACK).performClick()
        compose.waitForDescription(OPEN_READ)
    }

    @Test
    public fun `another habit's page takes the place of the one that is open`() {
        show()
        compose.onNodeWithContentDescription(OPEN_READ).performClick()
        compose.waitForWords(PAGE)

        tapReminderOf("Walk")

        assertPageOf("Walk")
        compose.onNodeWithContentDescription(BACK).performClick()
        compose.waitForDescription(OPEN_READ)
    }

    @Test
    public fun `an editor with changes is closed without a question`() {
        show()
        compose.onNodeWithContentDescription(OPEN_READ).performClick()
        compose.waitForWords(PAGE)
        compose.onNodeWithText(PAGE).performClick()
        compose.waitForWords("Edit habit")
        compose.onNode(hasText("Read") and hasSetTextAction()).performTextInput(" more")

        tapReminderOf("Walk")

        assertPageOf("Walk")
        compose.onNodeWithText("Edit habit").assertDoesNotExist()
        compose.onNodeWithText("Discard unsaved changes?").assertDoesNotExist()
    }

    @Test
    public fun `from another tab it goes to Today, and a sheet there closes`() {
        show()
        compose.onNodeWithContentDescription("Journal, tab 3 of 5").performClick()
        compose.waitForDescription("Filter entries")
        compose.onNodeWithContentDescription("Filter entries").performClick()
        compose.waitForWords("Mood")

        compose.runOnIdle { link = AppLink.Reminder.OfRoutine("routine-1") }
        compose.waitUntilNoWords("Mood")
        compose.waitForIdle()

        compose.onNodeWithContentDescription(TODAY_TAB).assertIsSelected()
        compose.onNodeWithText("Mood").assertDoesNotExist()
        compose.onNodeWithContentDescription(BACK).assertDoesNotExist()
        assertEquals(1, followed)
    }

    @Test
    public fun `the create menu closes`() {
        show()
        compose.onNodeWithContentDescription("Create").performClick()
        compose.waitForDescription("Close create menu")

        compose.runOnIdle { link = AppLink.Reminder.OfRoutine("routine-1") }
        compose.waitUntilNoDescription("Close create menu")
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Close create menu").assertDoesNotExist()
        assertEquals(1, followed)
    }

    @Test
    public fun `a habit that is gone leaves only Today`() {
        show()
        compose.onNodeWithContentDescription("Settings, tab 5 of 5").performClick()
        compose.waitForWords("Appearance")

        compose.runOnIdle { link = AppLink.Reminder.OfHabit("gone") }
        compose.waitForDescription(OPEN_READ)
        compose.waitForIdle()

        compose.onNodeWithContentDescription(TODAY_TAB).assertIsSelected()
        compose.onNodeWithText(PAGE).assertDoesNotExist()
        assertEquals(1, followed)
    }
}
