package com.habitspen.feature.settings.privacy

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.habitspen.core.data.AccountEvent
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.AccountPhone
import com.habitspen.feature.settings.onAccountPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

private val row = EventRow(
    id = 1,
    kind = "sign_in",
    title = "Signed in",
    line = "Dec 25, 12:00 · Galaxy A01 · 203.0.113.9",
    isThisOne = true,
)

/** **Recent activity**: the newest few, and all of the last 90 days in a sheet (ST-05). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class ActivityTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<ActivityEvent>()

    private fun show(state: ActivityUiState) {
        rule.compose.setContent { HpTheme { ActivitySection(state = state, onEvent = { events += it }) } }
    }

    private fun shows(words: String) {
        rule.compose.onNodeWithText(words).assertExists()
    }

    private fun AccountPhone.happened(count: Int) {
        repeat(count) {
            account.happened(
                AccountEvent(
                    id = (count - it).toLong(),
                    at = clock.instant() - Duration.ofDays(it.toLong()),
                    kind = "sign_in",
                    title = "Signed in",
                    device = if (it == 0) "Galaxy A01" else "",
                    ip = "203.0.113.9",
                    isThisPhone = false,
                ),
            )
        }
    }

    @Test
    public fun `an event says what, when and from where`() {
        show(ActivityUiState(card = Fetched.Have(listOf(row))))

        shows("Signed in · this device")
        shows("Dec 25, 12:00 · Galaxy A01 · 203.0.113.9")
        rule.compose.onNodeWithText("Show all activity").assertDoesNotExist()
    }

    @Test
    public fun `with more than it shows there is a way to all of it`() {
        show(ActivityUiState(card = Fetched.Have(listOf(row)), hasMore = true))

        rule.compose.onNodeWithText("Show all activity").performClick()

        assertEquals(listOf(ActivityEvent.ShowAll), events)
    }

    @Test
    public fun `nothing has happened yet`() {
        show(ActivityUiState(card = Fetched.Have(emptyList())))

        shows("Nothing yet.")
    }

    @Test
    public fun `without a connection it says so and offers another try`() {
        show(ActivityUiState(card = Fetched.Failed(message = "Offline", isOffline = true)))

        shows("Connect to the internet to see your recent activity.")
        rule.compose.onNodeWithText("Try again").performClick()

        assertEquals(listOf(ActivityEvent.Reload), events)
    }

    @Test
    public fun `the card takes the newest five and knows there is more`() {
        onAccountPhone {
            happened(8)
            val state = watch(ActivityViewModel(store, clock).state)

            val card = (state.value.card as Fetched.Have).value
            assertEquals(listOf(8L, 7L, 6L, 5L, 4L), card.map { it.id })
            assertEquals("Dec 25, 12:00 · Galaxy A01 · 203.0.113.9", card.first().line)
            assertEquals("Dec 24, 12:00 · 203.0.113.9", card[1].line)
            assertTrue(state.value.hasMore)
        }
    }

    @Test
    public fun `five or fewer are all there are`() {
        onAccountPhone {
            happened(5)
            val state = watch(ActivityViewModel(store, clock).state)

            assertFalse(state.value.hasMore)
        }
    }

    @Test
    public fun `the sheet reads fifty at a time until there are no older ones`() {
        onAccountPhone {
            happened(60)
            val model = ActivityViewModel(store, clock)
            val state = watch(model.state)

            model.onEvent(ActivityEvent.ShowAll)
            settle()
            assertEquals(50, state.value.sheet?.rows?.size)
            assertEquals(true, state.value.sheet?.hasMore)

            model.onEvent(ActivityEvent.ShowOlder)
            settle()
            assertEquals(60, state.value.sheet?.rows?.size)
            assertEquals(false, state.value.sheet?.hasMore)

            model.onEvent(ActivityEvent.Close)
            settle()
            assertNull(state.value.sheet)
        }
    }

    @Test
    public fun `older ones that don't get through leave what is there, with another try`() {
        onAccountPhone {
            happened(60)
            val model = ActivityViewModel(store, clock)
            val state = watch(model.state)
            model.onEvent(ActivityEvent.ShowAll)
            settle()
            server.online = false

            model.onEvent(ActivityEvent.ShowOlder)
            settle()
            assertEquals(50, state.value.sheet?.rows?.size)
            assertEquals(true, state.value.sheet?.problem?.isOffline)

            server.online = true
            model.onEvent(ActivityEvent.ShowOlder)
            settle()
            assertEquals(60, state.value.sheet?.rows?.size)
            assertNull(state.value.sheet?.problem)
        }
    }

    @Test
    public fun `the sheet has the rows, the way to older ones and Done`() {
        val sheet = ActivitySheetState(rows = listOf(row), hasMore = true, isBusy = false)
        rule.compose.setContent { HpTheme { ActivitySheet(state = sheet, onEvent = { events += it }) } }

        rule.compose.onNodeWithText("Show older").performClick()
        rule.compose.onNodeWithText("Done").performClick()

        assertEquals(listOf(ActivityEvent.ShowOlder, ActivityEvent.Close), events)
    }
}
