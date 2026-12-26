package com.habitspen.feature.settings.ai

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.onAccountPhone
import com.habitspen.feature.settings.privacy.Fetched
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** **AI & MCP**: the address, the setup steps and what is connected (ST-07). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class AiPageTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<AiEvent>()
    private var copies = 0
    private var newKeys = 0

    private fun show(state: AiUiState) {
        rule.compose.setContent {
            HpTheme {
                AiContent(
                    state = state,
                    onEvent = { events += it },
                    onNewKey = { newKeys++ },
                    onCopyUrl = { copies++ },
                    onBack = {},
                )
            }
        }
    }

    @Test
    public fun `the quick setup steps use the same address as Copy URL`() {
        val address = "https://example.org/custom/mcp"
        show(AiUiState(serverUrl = address))

        shows("Paste the Server URL above ($address).")
        tap("Cursor")
        shows("Set the server URL to $address.")
    }

    private fun shows(words: String) {
        rule.compose.onNodeWithText(words).assertExists()
    }

    private fun tap(words: String) {
        rule.compose.onNodeWithText(words).performScrollTo().performClick()
    }

    @Test
    public fun `the address is there before the server is asked, and can be copied`() {
        show(AiUiState())

        shows("https://web.habitspen.com/mcp")
        tap("Copy URL")

        assertEquals(1, copies)
    }

    @Test
    public fun `each AI app has its own three steps`() {
        show(AiUiState())

        shows("One-click OAuth sign-in in Claude Desktop or claude.ai.")
        shows("Paste the Server URL above (https://web.habitspen.com/mcp).")
        tap("Cursor")

        rule.compose.onNodeWithText("Cursor").assertIsSelected()
        shows("Complete Log in with Habits Pen OAuth, or set Authorization: Bearer <your key>.")
    }

    @Test
    public fun `a card says what it is, since when, and what it may do`() {
        show(AiUiState(connections = Fetched.Have(listOf(claude))))

        shows("1 of 20 active")
        shows("Claude Desktop")
        shows("Access key")
        shows("hp_pat_ab… · Created Dec 25, 14:05 · Last used 2 hours ago")
        shows("Always on")
        shows("Permanent deletion is never allowed.")
        tap("Revoke")
        rule.compose.onNodeWithContentDescription("Read journal entries").performScrollTo().performClick()

        assertEquals(listOf("AskRevoke", "Turn"), events.map { it.javaClass.simpleName })
    }

    @Test
    public fun `an app that never came says so`() {
        show(AiUiState(connections = Fetched.Have(listOf(claude.copy(isApp = true, lastUsedAgo = null)))))

        shows("OAuth app")
        shows("hp_pat_ab… · Created Dec 25, 14:05 · Never used")
    }

    @Test
    public fun `with all of them taken no more can be made`() {
        show(AiUiState(limit = 1, connections = Fetched.Have(listOf(claude))))

        rule.compose.onNodeWithText("New access key").assertIsNotEnabled()
    }

    @Test
    public fun `with none it says how to connect one`() {
        show(AiUiState(connections = Fetched.Have(emptyList())))

        shows("0 of 20 active")
        shows(
            "No AI apps or access keys connected yet. Connect with OAuth from your AI app or create a " +
                "Personal Access Key.",
        )
        tap("New access key")

        assertEquals(1, newKeys)
    }

    @Test
    public fun `without a connection it says so and offers another try`() {
        show(AiUiState(connections = Fetched.Failed(message = "Offline", isOffline = true)))

        shows("Connect to the internet to manage AI & MCP connections.")
        tap("Try again")

        assertEquals(listOf<AiEvent>(AiEvent.Retry), events)
    }

    @Test
    public fun `what is connected is read from the server`() {
        onAccountPhone {
            twoConnections()
            val state = watch(AiViewModel(store, clock).state)

            val rows = (state.value.connections as Fetched.Have).value
            assertEquals(listOf("Laptop key", "Claude"), rows.map { it.name })
            assertEquals(listOf("2 hours ago", null), rows.map { it.lastUsedAgo })
            assertEquals("Dec 24, 12:00", rows.first().created)
        }
    }

    @Test
    public fun `another try after no connection shows the list`() {
        onAccountPhone {
            twoConnections()
            server.online = false
            val model = AiViewModel(store, clock)
            val state = watch(model.state)
            assertEquals(true, (state.value.connections as Fetched.Failed).isOffline)

            server.online = true
            model.onEvent(AiEvent.Retry)
            settle()

            assertEquals(2, (state.value.connections as Fetched.Have).value.size)
        }
    }
}
