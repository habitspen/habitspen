package com.habitspen.feature.settings.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.habitspen.core.data.SyncStatus
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.index.SyncValue
import com.habitspen.feature.settings.index.syncValue
import com.habitspen.feature.settings.onAccountPhone
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** Every row of the sync card's table, and **Sync now** (ST-06, SY-03). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class SyncCardTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private var card by mutableStateOf(SyncCardState())

    private val events = mutableListOf<SyncEvent>()

    private fun show() {
        rule.compose.setContent { HpTheme { SyncCard(state = card, onEvent = { events += it }) } }
    }

    private fun shows(state: SyncCardState, vararg words: String) {
        card = state
        rule.compose.waitForIdle()
        words.forEach { rule.compose.onNodeWithText(it).assertExists() }
    }

    @Test
    public fun `each state has its words`() {
        show()

        shows(SyncCardState(), "Not synced yet.", "Nothing waiting to upload.")
        shows(
            SyncCardState(
                headline = SyncHeadline.FirstDownload,
                detail = SyncDetail.Downloading(items = 1_234),
                isSyncing = true,
            ),
            "Downloading your data…",
            "1,234 items loaded so far",
        )
        shows(
            SyncCardState(headline = SyncHeadline.Syncing, detail = SyncDetail.Downloading(0), isSyncing = true),
            "Syncing…",
            "Downloading from your account…",
        )
        shows(
            SyncCardState(headline = SyncHeadline.Syncing, detail = SyncDetail.Uploading, isSyncing = true),
            "Uploading your changes",
        )
        shows(
            SyncCardState(headline = SyncHeadline.UpdateRequired(message = null)),
            "Update required. Install the latest version of Habits Pen to keep syncing.",
        )
        shows(
            SyncCardState(headline = SyncHeadline.Offline, detail = SyncDetail.Waiting(1)),
            "Offline.",
            "1 change waiting to upload.",
        )
        shows(
            SyncCardState(headline = SyncHeadline.Problem("Too many requests."), detail = SyncDetail.Waiting(3)),
            "Too many requests.",
            "3 changes waiting to upload.",
        )
        shows(SyncCardState(headline = SyncHeadline.Synced("2 minutes ago")), "Synced 2 minutes ago.")
    }

    @Test
    public fun `what was refused and what only this phone holds can be dismissed`() {
        show()
        shows(
            SyncCardState(
                refused = "1 change couldn't be saved.",
                onlyHere = listOf("2 habits: your account is full."),
            ),
            "1 change couldn't be saved.",
            "2 habits: your account is full.",
        )

        rule.compose.onNodeWithContentDescription("Dismiss sync note").performClick()

        assertEquals(listOf(SyncEvent.Dismiss), events)
    }

    @Test
    public fun `Sync now waits while one is under way`() {
        show()
        shows(SyncCardState(headline = SyncHeadline.Syncing, isSyncing = true))

        rule.compose.onNodeWithText("Sync now").assertIsNotEnabled()
    }

    @Test
    public fun `the value beside the row is the first that fits`() {
        val busy = SyncStatus(running = true, offline = true)
        assertEquals(SyncValue.UpdateRequired, syncValue(busy.copy(updateRequired = true), waiting = 2))
        assertEquals(SyncValue.Downloading, syncValue(busy.copy(firstDownload = true), waiting = 2))
        assertEquals(SyncValue.Syncing, syncValue(busy, waiting = 2))
        assertEquals(SyncValue.Offline, syncValue(SyncStatus(offline = true), waiting = 2))
        assertEquals(SyncValue.Waiting(2), syncValue(SyncStatus(), waiting = 2))
        assertEquals(SyncValue.UpToDate, syncValue(SyncStatus(), waiting = 0))
    }

    @Test
    public fun `Sync now says how it went and the card says when`() {
        onAccountPhone {
            val model = SyncViewModel(store, clock)
            val state = watch(model.state)
            clock.advance(Duration.ofMinutes(2))

            model.onEvent(SyncEvent.SyncNow)
            settle()

            assertEquals(SyncNotice.Synced, state.value.notice)
            assertEquals(SyncHeadline.Synced("just now"), state.value.headline)
        }
    }

    @Test
    public fun `without a connection it says so`() {
        onAccountPhone {
            val model = SyncViewModel(store, clock)
            val state = watch(model.state)
            server.online = false

            model.onEvent(SyncEvent.SyncNow)
            settle()

            assertEquals(SyncNotice.Failed("Can't reach the server. Check your connection."), state.value.notice)
            assertEquals(SyncHeadline.Offline, state.value.headline)
        }
    }
}
