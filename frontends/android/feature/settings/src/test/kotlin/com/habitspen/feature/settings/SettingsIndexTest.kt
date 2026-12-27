package com.habitspen.feature.settings

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.index.IndexUiState
import com.habitspen.feature.settings.index.SettingsIndex
import com.habitspen.feature.settings.navigation.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Settings tab of a guest: what stands on it and where each thing leads (ST-01, GU-06). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class SettingsIndexTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val opened = mutableListOf<SettingsPage>()
    private val asked = mutableListOf<Boolean>()

    private fun show(index: IndexUiState = IndexUiState()) {
        rule.compose.setContent {
            HpTheme {
                SettingsIndex(
                    version = "5.0.0",
                    index = index,
                    onOpen = { opened += it },
                    onAccount = { asked += it },
                    bottomInset = 0.dp,
                )
            }
        }
    }

    @Test
    public fun `a guest who signed up can finish from the profile card`() {
        show(IndexUiState(pendingEmail = "guest@example.org"))

        rule.compose.onNodeWithText("Waiting for you to confirm guest@example.org").assertExists()
        rule.compose.onNodeWithText("Create account").assertDoesNotExist()
        rule.compose.onNodeWithText("Log in").assertDoesNotExist()
        tap("Log in to finish")

        assertEquals(listOf(false), asked)
    }

    private fun tap(words: String) {
        rule.compose.onNodeWithText(words).performScrollTo().performClick()
    }

    @Test
    public fun `the guest's card and the values of the rows`() {
        show()

        rule.compose.onNodeWithContentDescription("Account: Guest on this phone, No account · this phone only")
            .assertExists()
        rule.compose.onNodeWithText("Backup file").assertExists()
        rule.compose.onNodeWithText("Needs account").assertExists()
        rule.compose.onNodeWithText("5.0.0").assertExists()
    }

    @Test
    public fun `Privacy and security says Locked while the lock is on`() {
        rule.compose.setContent {
            HpTheme {
                SettingsIndex(
                    version = "5.0.0",
                    onOpen = {},
                    onAccount = {},
                    bottomInset = 0.dp,
                    isLocked = true,
                )
            }
        }

        rule.compose.onNodeWithText("Locked").assertExists()
    }

    @Test
    public fun `Log in and Create account open the page at each of the two`() {
        show()

        tap("Log in")
        tap("Create account")

        assertEquals(listOf(false, true), asked)
        assertEquals(emptyList<SettingsPage>(), opened)
    }

    @Test
    public fun `the card and every other row open their page`() {
        show()

        rule.compose.onNodeWithContentDescription("Account: Guest on this phone, No account · this phone only")
            .performClick()
        listOf("Account", "Appearance", "Notifications", "Privacy & security", "Data & sync", "AI & MCP", "About")
            .forEach(::tap)

        assertEquals(listOf(SettingsPage.ACCOUNT) + SettingsPage.entries, opened)
    }

    @Test
    public fun `what is in a card stands inside its border, as in today's app`() {
        show()

        val card = "Account: Guest on this phone, No account · this phone only"
        val row = rule.compose.onNodeWithContentDescription(card).getUnclippedBoundsInRoot()

        // 18 to the page's edge, 18 inside the card and 1 for its border.
        assertEquals(37f, row.left.value, 0.1f)
    }
}
