package com.habitspen.feature.settings

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.index.IndexAccount
import com.habitspen.feature.settings.index.IndexUiState
import com.habitspen.feature.settings.index.IndexViewModel
import com.habitspen.feature.settings.index.SettingsIndex
import com.habitspen.feature.settings.index.SyncValue
import com.habitspen.feature.settings.navigation.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Settings tab of an account (ST-01, ST-02). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class SettingsIndexSignedInTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val opened = mutableListOf<SettingsPage>()

    private fun show(index: IndexUiState) {
        rule.compose.setContent {
            HpTheme {
                SettingsIndex(
                    version = "5.0.0",
                    onOpen = { opened += it },
                    onAccount = {},
                    bottomInset = 0.dp,
                    index = index,
                )
            }
        }
    }

    @Test
    public fun `the card shows who is signed in and opens Account`() {
        show(IndexUiState(account = IndexAccount(name = "Sam", email = "sam@example.com")))

        rule.compose.onNodeWithContentDescription("Account: Sam, sam@example.com").performClick()
        rule.compose.onNodeWithText("Log in").assertDoesNotExist()
        rule.compose.onNodeWithText("Up to date").assertExists()
        rule.compose.onNodeWithText("Enabled").assertExists()
        assertEquals(listOf(SettingsPage.ACCOUNT), opened)
    }

    @Test
    public fun `without a name the address stands for it`() {
        show(IndexUiState(account = IndexAccount(name = "", email = "sam@example.com")))

        rule.compose.onNodeWithContentDescription("Account: sam@example.com, sam@example.com").assertExists()
    }

    @Test
    public fun `changes that wait are counted beside Data`() {
        show(IndexUiState(account = IndexAccount(name = "Sam", email = "sam@example.com"), sync = SyncValue.Waiting(3)))

        rule.compose.onNodeWithText("3 pending").assertExists()
    }

    @Test
    public fun `the phone's account is read from the store`() {
        onAccountPhone {
            val state = watch(IndexViewModel(store).state)

            assertEquals(IndexAccount(name = "Sam", email = "sam@example.com"), state.value.account)
            assertEquals(SyncValue.UpToDate, state.value.sync)
            // The pretend server is not the usual one.
            assertEquals(server.address, state.value.server)
            store.account.signOut()
            settle()
            assertNull(state.value.account)
        }
    }
}
