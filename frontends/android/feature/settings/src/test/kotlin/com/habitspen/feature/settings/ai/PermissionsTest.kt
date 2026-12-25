package com.habitspen.feature.settings.ai

import com.habitspen.core.data.AiRight
import com.habitspen.feature.settings.AccountPhone
import com.habitspen.feature.settings.onAccountPhone
import com.habitspen.feature.settings.privacy.Fetched
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** A switch of a connected app: at once on the screen, and only that one change to the server (ST-07). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class PermissionsTest {

    private fun AiViewModel.rights(id: String): Set<AiRight> =
        (state.value.connections as Fetched.Have).value.single { it.id == id }.rights

    private fun AccountPhone.changes(): List<String> =
        server.requests.filter { it.asked.startsWith("PATCH /mcp/connections/") }.map { it.body }

    @Test
    public fun `it moves at once and sends only itself`() {
        onAccountPhone {
            twoConnections()
            val model = AiViewModel(store, clock)
            val state = watch(model.state)

            model.onEvent(AiEvent.Turn(id = "key", right = AiRight.READ_JOURNAL, isOn = true))
            assertEquals(true, AiRight.READ_JOURNAL in model.rights("key"))
            settle()

            assertEquals(listOf("""{"can_read_journal":true}"""), changes())
            assertEquals(true, AiRight.READ_JOURNAL in account.rights.getValue("Laptop key"))
            assertEquals(AiNotice.PermissionsSaved, state.value.notice)
        }
    }

    @Test
    public fun `refused it goes back and the reason is said`() {
        onAccountPhone {
            twoConnections()
            val model = AiViewModel(store, clock)
            val state = watch(model.state)
            server.online = false

            model.onEvent(AiEvent.Turn(id = "key", right = AiRight.LOG_HABITS, isOn = false))
            assertEquals(false, AiRight.LOG_HABITS in model.rights("key"))
            settle()

            assertEquals(true, AiRight.LOG_HABITS in model.rights("key"))
            assertEquals(true, state.value.notice is AiNotice.Failed)
        }
    }

    // Reason: advanceTimeBy is the test library's way to stop between the two answers.
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    public fun `two quick changes of one go one after the other`() {
        onAccountPhone {
            twoConnections()
            server.latency = 1.seconds
            val model = AiViewModel(store, clock)
            val state = watch(model.state)
            settle()
            assertEquals(2, (state.value.connections as Fetched.Have).value.size)

            model.onEvent(AiEvent.Turn(id = "key", right = AiRight.ARCHIVE_HABITS, isOn = true))
            model.onEvent(AiEvent.Turn(id = "key", right = AiRight.ARCHIVE_HABITS, isOn = false))
            assertEquals(false, AiRight.ARCHIVE_HABITS in model.rights("key"))
            scope.advanceTimeBy(1_500.milliseconds)
            assertEquals(1, changes().size)
            settle()
            settle()

            assertEquals(listOf("""{"can_archive_habits":true}""", """{"can_archive_habits":false}"""), changes())
            assertEquals(false, AiRight.ARCHIVE_HABITS in account.rights.getValue("Laptop key"))
            assertEquals(false, AiRight.ARCHIVE_HABITS in model.rights("key"))
        }
    }
}
