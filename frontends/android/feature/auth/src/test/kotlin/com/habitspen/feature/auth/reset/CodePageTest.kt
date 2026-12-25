package com.habitspen.feature.auth.reset

import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val EMAIL = "someone@example.com"
private const val KEYBOARD_PX = 700

/** The pages of a new password as they look, and the one field under the six boxes (AC-04). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class CodePageTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    @Test
    public fun `the boxes are one field that takes digits, six at most`() {
        val typed = mutableListOf<String>()
        rule.compose.setContent {
            HpTheme { CodePage(state = CodeUiState(), email = EMAIL, onEvent = { note(it, typed) }, onBack = {}) }
        }
        val field = rule.compose.onNodeWithContentDescription("6-digit code")

        field.performTextInput("12")
        rule.compose.waitForIdle()
        field.performTextInput("ab")
        rule.compose.waitForIdle()
        field.performTextInput("3456789")
        rule.compose.waitForIdle()

        assertEquals(listOf("12"), typed)
        rule.compose.onNodeWithText("Verify code", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    public fun `the keyboard leaves the whole row of boxes in view`() {
        var view: View? = null
        rule.compose.setContent {
            view = LocalView.current
            HpTheme { CodePage(state = CodeUiState(), email = EMAIL, onEvent = {}, onBack = {}) }
        }
        rule.compose.waitForIdle()
        val keyboard = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, KEYBOARD_PX))
            .build()

        rule.compose.runOnIdle { ViewCompat.dispatchApplyWindowInsets(checkNotNull(view), keyboard) }
        rule.compose.waitForIdle()

        val boxes = rule.compose.onNodeWithContentDescription("6-digit code").fetchSemanticsNode()
        val room = rule.compose.onRoot().fetchSemanticsNode().size.height - KEYBOARD_PX
        val below = boxes.positionInRoot.y + boxes.size.height
        assertTrue("the boxes end at $below, the keyboard starts at $room", below <= room)
    }

    private fun note(event: CodeEvent, typed: MutableList<String>) {
        if (event is CodeEvent.Typed) typed += event.text
    }

    @Test
    public fun `asking where to send the code`() {
        rule.capture("e5_forgot") {
            ForgotPasswordPage(state = ForgotUiState(email = EMAIL), onEvent = {}, onBack = {})
        }
    }

    @Test
    public fun `three digits typed, in every theme and in large text`() {
        rule.captureMatrix(baseName = "e5_code") {
            CodePage(state = CodeUiState(code = "483", resendWait = 45), email = EMAIL, onEvent = {}, onBack = {})
        }
    }

    @Test
    public fun `the right code is spelled out`() {
        val state = CodeUiState(code = "483920", phase = CodePhase.ACCEPTED, resendWait = 45)

        rule.capture("e5_code_accepted") { CodePage(state = state, email = EMAIL, onEvent = {}, onBack = {}) }
    }

    @Test
    public fun `a wrong code is spelled out`() {
        val state = CodeUiState(code = "000000", phase = CodePhase.FAILED, resendWait = 45)

        rule.capture("e5_code_failed") { CodePage(state = state, email = EMAIL, onEvent = {}, onBack = {}) }
    }

    @Test
    public fun `the new password and passwords that differ`() {
        val state = NewPasswordUiState(password = "abcdefgh", repeat = "abc", mistake = ResetMistake.Mismatch)
        val links = NewPasswordLinks(onBack = {}, onLogIn = {})

        rule.capture("e5_new_password") {
            NewPasswordPage(state = state, email = EMAIL, onEvent = {}, links = links)
        }
    }
}
