package com.habitspen.feature.settings.account

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.onAccountPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Account page of an account: the profile and what the other sections offer (ST-02). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class AccountPageTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<AccountEvent>()
    private val sheets = mutableListOf<AccountSheet>()

    private fun show(state: AccountUiState) {
        rule.compose.setContent {
            HpTheme {
                AccountContent(state = state, onEvent = { events += it }, onSheet = { sheets += it }, onBack = {})
            }
        }
    }

    private fun tap(words: String) {
        rule.compose.onNodeWithText(words).performScrollTo().performClick()
    }

    @Test
    public fun `the four parts and what they open`() {
        show(AccountUiState(name = "Sam", email = "sam@example.com"))

        rule.compose.onNodeWithText("Profile").assertExists()
        rule.compose.onNodeWithText("Danger zone").assertExists()
        rule.compose.onNodeWithText("sam@example.com").assertExists()
        tap("Change email")
        tap("Change password")
        tap("Delete account")
        tap("Sign out")

        assertEquals(
            listOf(AccountSheet.CHANGE_EMAIL, AccountSheet.CHANGE_PASSWORD, AccountSheet.DELETE_ACCOUNT),
            sheets,
        )
        assertEquals(listOf(AccountEvent.AskSignOut), events)
    }

    @Test
    public fun `Save is grey until the name is another one`() {
        show(AccountUiState(name = "Sam", email = "sam@example.com"))

        rule.compose.onNodeWithText("Save").assertIsNotEnabled()
        rule.compose.onNodeWithContentDescription("Name").performTextReplacement("Sam Reed")
        rule.compose.waitForIdle()

        assertEquals(AccountEvent.NameTyped("Sam Reed"), events.last())
    }

    @Test
    public fun `a typed name can be saved, and a refusal is said under it`() {
        show(AccountUiState(name = "Sam", email = "sam@example.com", typed = "Ali", problem = "Too long"))

        rule.compose.onNodeWithText("Save").assertIsEnabled()
        rule.compose.onNodeWithText("Too long").assertExists()
    }

    @Test
    public fun `the name is saved on the server and the phone`() {
        onAccountPhone {
            val model = AccountViewModel(store)
            val state = watch(model.state)
            assertEquals("Sam", state.value.name)
            assertFalse(state.value.canSave)

            model.onEvent(AccountEvent.NameTyped("  Sam Reed "))
            settle()
            assertTrue(state.value.canSave)
            model.onEvent(AccountEvent.SaveName)
            settle()

            assertEquals("Sam Reed", account.name)
            assertEquals("Sam Reed", state.value.name)
            assertNull(state.value.typed)
            assertTrue(state.value.isNameSaved)
        }
    }

    @Test
    public fun `without a connection the name stays typed and the reason is shown`() {
        onAccountPhone {
            val model = AccountViewModel(store)
            val state = watch(model.state)
            server.online = false

            model.onEvent(AccountEvent.NameTyped("Ali"))
            model.onEvent(AccountEvent.SaveName)
            settle()

            assertEquals("Ali", state.value.typed)
            assertEquals("Can't reach the server. Check your connection.", state.value.problem)
            assertEquals("Sam", snapshot.meta.userName)
        }
    }

    /** Today's app gives its text fields its toolkit's wider spacing, 0.5 where a style names none. */
    @Test
    public fun `the name field has the spacing of today's fields`() {
        show(AccountUiState(name = "Sam", email = "sam@example.com"))

        assertEquals(0.5f, rule.compose.onNodeWithContentDescription("Name").spacing())
    }

    private fun SemanticsNodeInteraction.spacing(): Float {
        val found = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(found)
        return found.single().layoutInput.style.letterSpacing.value
    }
}
