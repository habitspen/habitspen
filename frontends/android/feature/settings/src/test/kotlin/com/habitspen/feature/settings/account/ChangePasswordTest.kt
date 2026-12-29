package com.habitspen.feature.settings.account

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.PASSWORD
import com.habitspen.feature.settings.onAccountPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** **Change password**: what it asks for, and what it does (ST-02). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class ChangePasswordTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val filled = AccountForm.Password(current = "old-one-1", new = "new-one-12", repeated = "new-one-12")

    private fun show(form: AccountForm) {
        rule.compose.setContent { HpTheme { AccountFormContent(form = form, onEvent = {}) } }
    }

    @Test
    public fun `what is wrong is said once a field was left`() {
        val short = AccountForm.Password(new = "abc", repeated = "abd")
        assertNull(short.typedProblem)
        assertEquals(PasswordProblem.TOO_SHORT, short.copy(wasLeft = true).typedProblem)
        assertEquals(
            PasswordProblem.MISMATCH,
            AccountForm.Password(new = "abcdefgh", repeated = "abc", wasLeft = true).typedProblem,
        )
        assertNull(AccountForm.Password(new = "abcdefgh", wasLeft = true).typedProblem)
    }

    @Test
    public fun `the button waits for all three`() {
        show(filled.copy(repeated = "new-one-1"))

        rule.compose
            .onNodeWithText("Changing it signs out every other device and disconnects AI apps and access keys.")
            .assertExists()
        rule.compose.onNodeWithText("At least 8 characters.").assertExists()
        // The title says the same words; the button is the second.
        rule.compose.onNodeWithText("Cancel").assertExists()
    }

    @Test
    public fun `each password can be shown`() {
        show(filled)

        rule.compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Show password"))[0].performClick()

        rule.compose.onNodeWithContentDescription("Hide password").assertExists()
        rule.compose.onNodeWithText("Changing…").assertDoesNotExist()
    }

    @Test
    public fun `a hidden password isn't handed to accessibility services`() {
        show(filled)

        val fields = rule.compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()

        assertEquals(3, fields.size)
        fields.forEach { field ->
            val handedOut = field.config[SemanticsProperties.EditableText].text
            assertTrue(handedOut, handedOut.isNotEmpty() && handedOut.all { it == '•' })
        }
    }

    @Test
    public fun `while it is sent the button says so and takes no tap`() {
        show(filled.copy(isBusy = true))

        rule.compose.onNodeWithText("Changing…").performScrollTo().assertIsNotEnabled()
    }

    @Test
    public fun `with all three it can be tapped`() {
        show(filled.copy(repeated = "new-one-12", current = "x"))

        rule.compose.onAllNodes(androidx.compose.ui.test.hasText("Change password"))[1]
            .performScrollTo()
            .assertIsEnabled()
    }

    @Test
    public fun `the password is changed and the sheet goes`() {
        onAccountPhone {
            val model = AccountSheetViewModel(store)
            model.onEvent(AccountSheetEvent.Open(AccountSheet.CHANGE_PASSWORD))
            model.onEvent(AccountSheetEvent.Typed(AccountField.PASSWORD, PASSWORD))
            model.onEvent(AccountSheetEvent.Typed(AccountField.NEW_PASSWORD, "new-one-12"))
            model.onEvent(AccountSheetEvent.Typed(AccountField.REPEATED_PASSWORD, "new-one-12"))

            model.onEvent(AccountSheetEvent.Submit)
            settle()

            assertEquals("new-one-12", account.password)
            assertNull(model.state.value.form)
            assertTrue(model.state.value.isPasswordChanged)
        }
    }

    @Test
    public fun `a wrong current password keeps the sheet`() {
        onAccountPhone {
            val model = AccountSheetViewModel(store)
            model.onEvent(AccountSheetEvent.Open(AccountSheet.CHANGE_PASSWORD))
            model.onEvent(AccountSheetEvent.Typed(AccountField.PASSWORD, "wrong"))
            model.onEvent(AccountSheetEvent.Typed(AccountField.NEW_PASSWORD, "new-one-12"))
            model.onEvent(AccountSheetEvent.Typed(AccountField.REPEATED_PASSWORD, "new-one-12"))

            model.onEvent(AccountSheetEvent.Submit)
            settle()

            assertEquals("Wrong password", model.state.value.form?.problem)
            assertEquals(PASSWORD, account.password)
        }
    }

    /** Today's app gives its text fields its toolkit's wider spacing, 0.5 where a style names none. */
    @Test
    public fun `a shown password has the spacing of today's fields`() {
        show(filled)

        rule.compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Show password"))[0].performClick()
        rule.compose.waitForIdle()

        assertEquals(0.5f, rule.compose.onAllNodes(hasSetTextAction())[0].spacing())
    }

    private fun SemanticsNodeInteraction.spacing(): Float {
        val found = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(found)
        return found.single().layoutInput.style.letterSpacing.value
    }
}
