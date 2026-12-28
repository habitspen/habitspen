package com.habitspen.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import com.habitspen.core.security.LockState
import com.habitspen.core.ui.ToastWords
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

private const val OPEN_READ = "Open Read"
private const val PAGE = "Edit"
private const val LOCKED = "Habits Pen is locked."
private const val TODAY_TAB = "Today, tab 1 of 5"
private const val SETTINGS_TAB = "Settings, tab 5 of 5"
private const val NOT_YET = "Comes in a later stage of the new app."
private const val DELETE_QUESTION = "Delete habit"

/** A call that puts a window of its own over the app, and so over the lock. */
private val OWN_WINDOW = Regex("(?<![A-Za-z])(AlertDialog|Dialog|Popup|ModalBottomSheet|DropdownMenu)\\(")

/** Nothing gets past the lock: touch, Back, a keyboard, TalkBack, toasts or a window (stage-d.md §4.5). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1200dp-xhdpi")
public class LockCoversTest {

    @get:Rule
    public val compose = createAndroidComposeRule<ComponentActivity>()

    private val phone = AppPhone()
    private var state by mutableStateOf(AppUiState(screenMode = AppScreenMode.Home))
    private var inputMode: InputModeManager? = null
    private val events = mutableListOf<AppEvent>()

    @After
    public fun close() {
        phone.close()
    }

    private fun show() {
        val features = phone.features()
        compose.setContent {
            inputMode = LocalInputModeManager.current
            AppRoot(
                state = state,
                playColdIntro = false,
                onColdIntroFinished = {},
                onEvent = { events += it },
                features = features,
            )
        }
        compose.waitForDescription(OPEN_READ)
    }

    private fun lock(isLocked: Boolean = true) {
        compose.runOnIdle { state = state.copy(lock = LockState(isLocked = isLocked)) }
        compose.waitForIdle()
    }

    private fun pressBack() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    public fun `a start that is locked draws the lock over Home from the first picture`() {
        val features = phone.features()
        state = state.copy(lock = LockState(isLocked = true))
        compose.setContent {
            AppRoot(state = state, playColdIntro = false, onColdIntroFinished = {}, onEvent = {}, features = features)
        }

        compose.onNodeWithText(LOCKED).assertExists()
        compose.onNodeWithContentDescription(OPEN_READ).assertDoesNotExist()
    }

    @Test
    public fun `a tapped notification waits for the lock to open`() {
        show()
        lock()
        compose.runOnIdle {
            state = state.copy(link = AppLink.Reminder.OfHabit(phone.habits.getValue("Walk")), linkHabit = null)
        }
        compose.waitForIdle()
        assertEquals(emptyList<AppEvent>(), events)

        lock(isLocked = false)

        compose.waitUntil(timeoutMillis = 60_000L) { AppEvent.LinkFollowed in events }
    }

    @Test
    public fun `TalkBack reaches the lock page and nothing below it`() {
        show()

        lock()

        compose.onNodeWithText(LOCKED).assertExists()
        compose.onNodeWithContentDescription(OPEN_READ).assertDoesNotExist()
        compose.onNodeWithContentDescription(SETTINGS_TAB).assertDoesNotExist()
    }

    @Test
    public fun `a touch goes no further than the lock`() {
        show()
        val tile = compose.onNodeWithContentDescription(OPEN_READ).fetchSemanticsNode().boundsInRoot.center
        val tab = compose.onNodeWithContentDescription(SETTINGS_TAB).fetchSemanticsNode().boundsInRoot.center
        lock()

        for (place in listOf<Offset>(tile, tab)) {
            compose.onRoot().performTouchInput { click(place) }
        }
        lock(isLocked = false)

        compose.onNodeWithText(PAGE).assertDoesNotExist()
        compose.onNodeWithContentDescription(TODAY_TAB).assertIsSelected()
        compose.onNodeWithText("Appearance").assertIsNotDisplayed()
        compose.onNodeWithContentDescription(OPEN_READ).assertIsDisplayed()
    }

    @Test
    public fun `Back does nothing, and the page below is still there after it`() {
        show()
        compose.onNodeWithContentDescription(OPEN_READ).performClick()
        compose.waitForWords(PAGE)
        lock()

        pressBack()
        pressBack()
        lock(isLocked = false)

        compose.onNodeWithText(PAGE).assertExists()
        // The same press closes the page once the app is open again.
        pressBack()
        compose.waitForDescription(OPEN_READ)
        compose.onNodeWithText(PAGE).assertDoesNotExist()
    }

    @Test
    public fun `Back also leaves a sheet and Edit layout as they were`() {
        show()
        compose.onNodeWithText("Write about today").performClick()
        compose.waitForWords("Cancel")
        lock()

        pressBack()
        lock(isLocked = false)

        compose.onNodeWithText("Cancel").assertExists()
    }

    // Reason: Compose's key presses are still marked experimental.
    @OptIn(ExperimentalTestApi::class)
    @Test
    public fun `a keyboard's Tab key finds only the button on the lock page`() {
        show()
        // A key was pressed on a real keyboard: Android then lets buttons take the focus.
        compose.runOnIdle { inputMode?.requestInputMode(InputMode.Keyboard) }
        lock()

        repeat(times = 3) {
            compose.onRoot().performKeyInput {
                pressKey(Key.Tab)
                pressKey(Key.Enter)
            }
        }
        compose.waitForIdle()

        assertTrue("$events", events.isNotEmpty() && events.all { it == AppEvent.Unlock })
        lock(isLocked = false)
        compose.onNodeWithText(PAGE).assertDoesNotExist()
        compose.onNodeWithContentDescription(OPEN_READ).assertExists()
    }

    @Test
    public fun `a toast is under the lock`() {
        show()
        lock()

        compose.runOnIdle {
            state = state.copy(
                toast = AppToastRequest(id = 1, kind = AppToastKind.Words(ToastWords(NOT_YET))),
            )
        }
        compose.waitForIdle()

        compose.onNodeWithText(NOT_YET).assertDoesNotExist()
    }

    @Test
    public fun `a question in a window of its own is put away, and comes back`() {
        show()
        compose.onNodeWithContentDescription(OPEN_READ).performClick()
        compose.waitForWords(PAGE)
        compose.onNodeWithText(PAGE).performClick()
        compose.waitForWords("Edit habit")
        compose.onNodeWithText(DELETE_QUESTION).performScrollTo().performClick()
        compose.waitForWords("Delete Read?")

        lock()
        compose.onNodeWithText("Delete Read?").assertDoesNotExist()

        lock(isLocked = false)
        compose.onNodeWithText("Delete Read?").assertExists()
    }

    @Test
    public fun `everything that opens a window of its own asks whether it is covered`() {
        val root = File("..").canonicalFile
        val opening = listOf("app", "core", "feature")
            .flatMap { File(root, it).walkTopDown().filter { file -> file.extension == "kt" }.toList() }
            .filter { it.invariantSeparatorsPath.contains("/src/main/") }
            .filter { OWN_WINDOW.containsMatchIn(it.readText()) }

        assertTrue("The search found nothing to check", opening.isNotEmpty())
        assertEquals(
            emptyList<String>(),
            opening.filterNot { "LocalHpCovered" in it.readText() }.map { it.name },
        )
    }
}
