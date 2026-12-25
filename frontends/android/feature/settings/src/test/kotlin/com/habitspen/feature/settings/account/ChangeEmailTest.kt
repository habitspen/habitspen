package com.habitspen.feature.settings.account

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.PASSWORD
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

/** **Change email**: when an address is called wrong, and what sending the link does (ST-02). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class ChangeEmailTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val empty = AccountForm.Email(current = "sam@example.com")

    private fun show(form: AccountForm, onEvent: (AccountSheetEvent) -> Unit = {}) {
        rule.compose.setContent { HpTheme { AccountFormContent(form = form, onEvent = onEvent) } }
    }

    @Test
    public fun `an address has one at, no space and a domain of two parts`() {
        listOf("a@b.co", " sam@mail.example.com ").forEach { assertTrue(it, isEmailValid(it)) }
        listOf("", "sam", "@b.co", "a@b", "a@b.", "a@.co", "a b@c.de", "a@@b.co", "a@b@c.de")
            .forEach { assertFalse(it, isEmailValid(it)) }
    }

    @Test
    public fun `it is called wrong at once only when no typing can mend it`() {
        assertFalse(empty.copy(email = "sam").isEmailWrong)
        assertTrue(empty.copy(email = "sam reed").isEmailWrong)
        assertTrue(empty.copy(email = "sam@@").isEmailWrong)
        assertTrue(empty.copy(email = "sam", wasLeft = true).isEmailWrong)
        // Leaving an empty field says nothing; asking to send does.
        assertFalse(empty.copy(wasLeft = true).isEmailWrong)
        assertTrue(empty.copy(wasSubmitted = true).isEmailWrong)
    }

    @Test
    public fun `the link is asked for only with an address and the password`() {
        show(empty.copy(email = "new@example.com"))

        rule.compose.onNodeWithText("Send the link").assertIsNotEnabled()
        rule.compose.onNodeWithText(
            "We’ll send a link to the new address. Your account keeps its current address until you open it.",
        ).assertExists()
    }

    @Test
    public fun `what is typed reaches the form`() {
        val events = mutableListOf<AccountSheetEvent>()
        show(empty) { events += it }

        rule.compose.onNodeWithText("New email").performTextInput("new@example.com")
        rule.compose.onNodeWithText("Password").performTextInput("secret")
        rule.compose.onNodeWithText("Cancel").performClick()
        rule.compose.waitForIdle()

        assertTrue(AccountSheetEvent.Typed(AccountField.EMAIL, "new@example.com") in events)
        assertTrue(AccountSheetEvent.Typed(AccountField.PASSWORD, "secret") in events)
        assertTrue(AccountSheetEvent.Close in events)
    }

    @Test
    public fun `after sending it says where to look`() {
        show(empty.copy(sentTo = "new@example.com"))

        rule.compose.onNodeWithText("Check your new inbox").assertExists()
        rule.compose.onNodeWithText(
            "We sent a link to new@example.com. Open it within 24 hours to switch. " +
                "Until then you log in with sam@example.com.",
        ).assertExists()
        rule.compose.onNodeWithText("Done").assertExists()
    }

    @Test
    public fun `a link is sent, and the account keeps its address until it is opened`() {
        onAccountPhone {
            val model = AccountSheetViewModel(store)
            model.onEvent(AccountSheetEvent.Open(AccountSheet.CHANGE_EMAIL))
            model.onEvent(AccountSheetEvent.Typed(AccountField.EMAIL, " new@example.com "))
            model.onEvent(AccountSheetEvent.Typed(AccountField.PASSWORD, PASSWORD))

            model.onEvent(AccountSheetEvent.Submit)
            settle()

            val form = checkNotNull(model.state.value.form) as AccountForm.Email
            assertEquals("new@example.com", form.sentTo)
            assertEquals("", form.password)
            assertEquals("sam@example.com", snapshot.meta.userEmail)
        }
    }

    @Test
    public fun `a wrong password is said in the sheet until something is typed`() {
        onAccountPhone {
            val model = AccountSheetViewModel(store)
            model.onEvent(AccountSheetEvent.Open(AccountSheet.CHANGE_EMAIL))
            model.onEvent(AccountSheetEvent.Typed(AccountField.EMAIL, "new@example.com"))
            model.onEvent(AccountSheetEvent.Typed(AccountField.PASSWORD, "wrong"))

            model.onEvent(AccountSheetEvent.Submit)
            settle()

            assertEquals("Wrong password", model.state.value.form?.problem)
            model.onEvent(AccountSheetEvent.Typed(AccountField.PASSWORD, "wron"))
            assertNull(model.state.value.form?.problem)
            model.onEvent(AccountSheetEvent.Close)
            assertNull(model.state.value.form)
        }
    }
}
