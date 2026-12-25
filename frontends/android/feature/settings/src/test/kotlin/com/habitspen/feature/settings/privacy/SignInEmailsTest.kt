package com.habitspen.feature.settings.privacy

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.onAccountPhone
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val SWITCH = "Email me about new sign-ins"

/** **New sign-in emails**: a switch kept on the server for the account (ST-05). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class SignInEmailsTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<SecurityEvent>()

    private fun show(state: SecurityUiState) {
        rule.compose.setContent { HpTheme { SignInEmailsSection(state = state, onEvent = { events += it }) } }
    }

    @Test
    public fun `the switch asks for the other way`() {
        show(SecurityUiState(signInEmails = true))

        rule.compose.onNodeWithContentDescription(SWITCH).assertIsOn().performClick()

        assertEquals(listOf(SecurityEvent.SetEmails(false)), events)
    }

    @Test
    public fun `until the server was asked it can't be moved, and there is a way to try again`() {
        show(SecurityUiState(signInEmails = null))

        rule.compose.onNodeWithContentDescription(SWITCH).assertIsOff().assertIsNotEnabled()
        rule.compose.onNodeWithText("Connect to the internet to see this setting.").assertExists()
        rule.compose.onNodeWithText("Try again").performClick()

        assertEquals(listOf(SecurityEvent.RetryEmails), events)
    }

    @Test
    public fun `turned on it is kept on the server and said`() {
        onAccountPhone {
            val model = SecurityViewModel(store, clock)
            val state = watch(model.state)
            assertEquals(false, state.value.signInEmails)

            model.onEvent(SecurityEvent.SetEmails(true))
            settle()

            assertEquals(true, account.signInEmails)
            assertEquals(true, state.value.signInEmails)
            assertEquals(SecurityNotice.EmailsSet(true), state.value.notice)
        }
    }

    @Test
    public fun `refused it stays as it was and the reason is said`() {
        onAccountPhone {
            val model = SecurityViewModel(store, clock)
            val state = watch(model.state)
            server.online = false

            model.onEvent(SecurityEvent.SetEmails(true))
            settle()

            assertEquals(false, state.value.signInEmails)
            assertEquals(true, state.value.notice is SecurityNotice.Failed)
        }
    }
}
