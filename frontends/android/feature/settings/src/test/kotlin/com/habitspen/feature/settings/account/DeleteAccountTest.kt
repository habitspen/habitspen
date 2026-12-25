package com.habitspen.feature.settings.account

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.habitspen.core.data.Mode
import com.habitspen.core.data.SessionEnd
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.EMAIL
import com.habitspen.feature.settings.PASSWORD
import com.habitspen.feature.settings.onAccountPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** **Delete your account?** asks for the password and takes the phone's copy too (ST-02). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class DeleteAccountTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    @Test
    public fun `the sheet says what goes and waits for the password`() {
        rule.compose.setContent { HpTheme { AccountFormContent(form = AccountForm.Delete(), onEvent = {}) } }

        rule.compose.onNodeWithText("Delete your account?").assertExists()
        rule.compose.onNodeWithText(
            "This removes your habits, your log, your notes and the account itself, and signs out every device. " +
                "It can't be undone. Copies in the server's encrypted backups disappear within 32 days.",
        ).assertExists()
        rule.compose.onNodeWithText("Delete my account").performScrollTo().assertIsNotEnabled()
        rule.compose.onNodeWithText("Keep my account").assertExists()
    }

    @Test
    public fun `with the right password the account and the phone's copy go`() {
        onAccountPhone {
            val model = AccountSheetViewModel(store)
            model.onEvent(AccountSheetEvent.Open(AccountSheet.DELETE_ACCOUNT))
            model.onEvent(AccountSheetEvent.Typed(AccountField.PASSWORD, PASSWORD))

            model.onEvent(AccountSheetEvent.Submit)
            settle()

            assertFalse(EMAIL in server.accounts)
            assertEquals(Mode.SIGNED_OUT, snapshot.meta.mode)
            assertEquals(SessionEnd.DELETED_HERE, snapshot.meta.sessionEnded)
            assertNull(model.state.value.form)
        }
    }

    @Test
    public fun `a wrong password deletes nothing`() {
        onAccountPhone {
            val model = AccountSheetViewModel(store)
            model.onEvent(AccountSheetEvent.Open(AccountSheet.DELETE_ACCOUNT))
            model.onEvent(AccountSheetEvent.Typed(AccountField.PASSWORD, "wrong"))

            model.onEvent(AccountSheetEvent.Submit)
            settle()

            assertEquals("Wrong password", model.state.value.form?.problem)
            assertEquals(Mode.SIGNED_IN, snapshot.meta.mode)
        }
    }
}
