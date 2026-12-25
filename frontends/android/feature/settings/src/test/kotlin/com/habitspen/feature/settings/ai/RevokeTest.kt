package com.habitspen.feature.settings.ai

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.onAccountPhone
import com.habitspen.feature.settings.privacy.Fetched
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** **Revoke** asks first, then ends the connection (ST-07). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class RevokeTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    @Test
    public fun `the card names it and offers both ways`() {
        val events = mutableListOf<AiEvent>()
        rule.compose.setContent { HpTheme { RevokeCard(row = claude, onEvent = { events += it }) } }

        rule.compose.onNodeWithText("Revoke Claude Desktop?").assertExists()
        rule.compose.onNodeWithText("This app or key will lose access to your Habits Pen account immediately.")
            .assertExists()
        rule.compose.onNodeWithText("Cancel").performClick()
        rule.compose.onNodeWithText("Revoke access").performClick()

        assertEquals(listOf(AiEvent.Keep, AiEvent.Revoke), events)
    }

    @Test
    public fun `asked and kept nothing changes, asked and confirmed it is gone`() {
        onAccountPhone {
            twoConnections()
            val model = AiViewModel(store, clock)
            val state = watch(model.state)

            model.onEvent(AiEvent.AskRevoke("key"))
            assertEquals("Laptop key", state.value.asking?.name)
            model.onEvent(AiEvent.Keep)
            settle()
            assertNull(state.value.asking)
            assertEquals(2, account.rights.size)

            model.onEvent(AiEvent.AskRevoke("key"))
            model.onEvent(AiEvent.Revoke)
            settle()

            assertEquals(setOf("Claude"), account.rights.keys)
            assertEquals(listOf("Claude"), (state.value.connections as Fetched.Have).value.map { it.name })
            assertEquals(AiNotice.Revoked("Laptop key"), state.value.notice)
        }
    }

    @Test
    public fun `one that doesn't get through stays, and the reason is said`() {
        onAccountPhone {
            twoConnections()
            val model = AiViewModel(store, clock)
            val state = watch(model.state)
            server.online = false

            model.onEvent(AiEvent.AskRevoke("app"))
            model.onEvent(AiEvent.Revoke)
            settle()

            assertEquals(2, (state.value.connections as Fetched.Have).value.size)
            assertEquals(true, state.value.notice is AiNotice.Failed)
        }
    }
}
