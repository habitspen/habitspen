package com.habitspen.feature.settings.privacy

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.AccountPhone
import com.habitspen.feature.settings.onAccountPhone
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

private val rows = listOf(
    DeviceRow(id = "1", name = "Galaxy A01", isPhone = true, activeAgo = "just now", isThisOne = true),
    DeviceRow(id = "2", name = "Edge on Windows", isPhone = false, activeAgo = "2 hours ago", isThisOne = false),
)

/** **Signed-in devices**: this phone first, and signing the others out (ST-05). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class DevicesTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<SecurityEvent>()

    private fun show(state: SecurityUiState) {
        rule.compose.setContent { HpTheme { DevicesSection(state = state, onEvent = { events += it }) } }
    }

    private fun shows(words: String) {
        rule.compose.onNodeWithText(words).assertExists()
    }

    /** Three devices on the server: an older browser, this phone and a newer browser. */
    private fun AccountPhone.threeDevices() {
        val now = clock.instant()
        account.signedIn(id = "old", name = "Old laptop", platform = "web", lastUsedAt = now - Duration.ofDays(3))
        account.signedIn(id = "me", name = "This phone", platform = "android", lastUsedAt = now, isThisPhone = true)
        account.signedIn(id = "new", name = "Work laptop", platform = "web", lastUsedAt = now - Duration.ofHours(2))
    }

    @Test
    public fun `the count, this device and a way to sign out each other one`() {
        show(SecurityUiState(devices = Fetched.Have(rows)))

        shows("Signed-in devices · 2 of 16")
        shows(
            "A device stays signed in until you sign it out or it goes unused for 14 days. " +
                "Up to 16 signed-in devices.",
        )
        shows("Galaxy A01 · this device")
        shows("Active just now")
        rule.compose.onNodeWithContentDescription("Sign out Galaxy A01").assertDoesNotExist()
        rule.compose.onNodeWithContentDescription("Sign out Edge on Windows").performClick()
        rule.compose.onNodeWithText("Sign out all other devices").performClick()

        assertEquals(listOf(SecurityEvent.SignOutDevice("2"), SecurityEvent.SignOutOthers), events)
    }

    @Test
    public fun `alone there is nothing to sign out`() {
        show(SecurityUiState(devices = Fetched.Have(rows.take(1))))

        rule.compose.onNodeWithText("Sign out all other devices").assertDoesNotExist()
    }

    @Test
    public fun `without a connection it says so and offers another try`() {
        show(SecurityUiState(devices = Fetched.Failed(message = "Offline", isOffline = true)))

        shows("Signed-in devices")
        shows("Connect to the internet to see your devices.")
        rule.compose.onNodeWithText("Try again").performClick()

        assertEquals(listOf(SecurityEvent.RetryDevices), events)
    }

    @Test
    public fun `while one is being signed out the buttons take no tap`() {
        show(SecurityUiState(devices = Fetched.Have(rows), isDevicesBusy = true))

        rule.compose.onNodeWithText("Sign out all other devices").assertIsNotEnabled()
        rule.compose.onNodeWithContentDescription("Sign out Edge on Windows").assertIsNotEnabled()
    }

    @Test
    public fun `this phone stands first and the rest by who was here last`() {
        onAccountPhone {
            threeDevices()
            val state = watch(SecurityViewModel(store, clock).state)

            val list = (state.value.devices as Fetched.Have).value
            assertEquals(listOf("me", "new", "old"), list.map { it.id })
            assertEquals(listOf("just now", "2 hours ago", "3 days ago"), list.map { it.activeAgo })
        }
    }

    @Test
    public fun `a device signed out is named, and the list is asked again`() {
        onAccountPhone {
            threeDevices()
            val model = SecurityViewModel(store, clock)
            val state = watch(model.state)

            model.onEvent(SecurityEvent.SignOutDevice("new"))
            settle()

            assertEquals(listOf("old", "me"), account.deviceIds)
            assertEquals(2, (state.value.devices as Fetched.Have).value.size)
            assertEquals(SecurityNotice.DeviceSignedOut("Work laptop"), state.value.notice)
            assertEquals(1, state.value.changes)
        }
    }

    @Test
    public fun `signing out all the others counts them`() {
        onAccountPhone {
            threeDevices()
            val model = SecurityViewModel(store, clock)
            val state = watch(model.state)

            model.onEvent(SecurityEvent.SignOutOthers)
            settle()

            assertEquals(listOf("me"), account.deviceIds)
            assertEquals(SecurityNotice.OthersSignedOut(2), state.value.notice)
        }
    }

    @Test
    public fun `a sign-out that doesn't get through shows why in place of the list`() {
        onAccountPhone {
            threeDevices()
            val model = SecurityViewModel(store, clock)
            val state = watch(model.state)
            server.online = false

            model.onEvent(SecurityEvent.SignOutDevice("new"))
            settle()

            assertEquals(true, (state.value.devices as Fetched.Failed).isOffline)
            assertEquals(3, account.deviceIds.size)

            server.online = true
            model.onEvent(SecurityEvent.RetryDevices)
            settle()
            assertEquals(3, (state.value.devices as Fetched.Have).value.size)
        }
    }
}
