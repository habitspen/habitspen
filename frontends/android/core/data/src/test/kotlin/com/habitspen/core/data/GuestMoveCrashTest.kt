package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.syncprotocol.DayNoteWire
import com.habitspen.core.testing.Fate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val STOP = "stopped here"

/**
 * Android ends the app at any point of a guest's move (C2, 04c §2.4): everything of the guest's is on
 * the phone at every moment, and after logging in once more all of it is in the account, once.
 */
public class GuestMoveCrashTest {

    private enum class Account { NEW, EMPTY, FULL }

    @Test
    public fun `stopped between the sign-in and the first request`() {
        val stops = listOf(
            StoreStepHooks(afterSessionSaved = { error(STOP) }),
            StoreStepHooks(afterMovePrepared = { error(STOP) }),
        )
        for (account in Account.entries) for (stop in stops) stoppedAtOnce(account, stop)
    }

    private fun stoppedAtOnce(kind: Account, stop: StoreStepHooks): Unit = syncTest {
        val phone = guest(kind)
        phone.restart(hooks = stop)
        assertFailsWith<IllegalStateException>("$kind") { phone.moveIn() }
        phone.restart()
        arrives(phone, kind, label = "$kind")
    }

    @Test
    public fun `stopped at every request, before and after the server saved it`() {
        for (account in Account.entries) {
            for (lost in listOf(Fate.LOST_ON_THE_WAY, Fate.ANSWER_LOST)) {
                val count = requestsOf(account)
                assertTrue(count >= FEWEST_REQUESTS)
                for (number in 0 until count) stoppedAt(account, number, lost)
            }
        }
    }

    private fun stoppedAt(kind: Account, number: Int, lost: Fate): Unit = syncTest {
        val label = "$kind, $lost at request $number"
        val phone = guest(kind)
        val first = server.requests.size
        server.fate = {
            when {
                it.number < first + number -> Fate.ANSWERED
                it.number == first + number -> lost
                else -> Fate.LOST_ON_THE_WAY
            }
        }
        phone.moveIn()
        moment()
        phone.restart()
        moment()
        server.fate = { Fate.ANSWERED }
        arrives(phone, kind, label)
    }

    /** Everything is there now, and in the account once the move goes on. */
    private suspend fun SyncWorld.arrives(phone: SyncWorld.Phone, kind: Account, label: String) {
        assertTrue(phone.snapshot.habits.map { it.name }.containsAll(listOf("Read", "Swim")), label)
        assertNull(actual = phone.meta(MetaKey.WIPE_PENDING), message = label)
        if (phone.snapshot.meta.mode == Mode.SIGNED_IN) phone.store.sync.syncNow() else phone.moveIn()
        moment()

        val theirs = if (kind == Account.FULL) (1..THERE).map { "There $it" } else emptyList()
        assertEquals(
            expected = (listOf("Read", "Swim") + theirs).sorted(),
            actual = account.habitNames,
            message = label,
        )
        assertEquals(expected = listOf("First", "Second"), actual = account.titles, message = label)
        assertEquals(expected = 1, actual = account.journals.count { !it.deleted }, message = label)
        assertEquals(expected = 1, actual = account.entries.size, message = label)
        val note = if (kind == Account.FULL) "rain\n\nsunny" else "sunny"
        assertEquals(expected = note, actual = account.dayNotes.single().note, message = label)
        assertEquals(expected = account.habitNames.size, actual = phone.snapshot.habits.size, message = label)
        assertEquals(expected = 0, actual = phone.waiting(), message = label)
        assertNull(actual = phone.meta(MetaKey.GUEST_MOVE), message = label)
        assertTrue(server.refusals.isEmpty(), label)
        phone.assertShowsItsFile()
    }

    private suspend fun SyncWorld.guest(kind: Account): SyncWorld.Phone {
        server.pageRows = 3
        val phone = phone()
        phone.startAsGuest()
        if (kind == Account.NEW) {
            phone.store.account.signUp(server = server.address, email = EMAIL, password = "right", name = "Sam")
            account.confirmed = true
        } else {
            server.addAccount(EMAIL)
        }
        if (kind == Account.FULL) {
            for (number in 1..THERE) account.put(habitWire(id = uuid(number), name = "There $number", at = 5))
            account.put(
                DayNoteWire(day = "$GUEST_DAY", note = "rain", updatedAt = 5),
            )
        }
        return phone
    }

    private fun requestsOf(kind: Account): Int {
        var count = 0
        syncTest {
            val phone = guest(kind)
            val before = server.requests.size
            phone.moveIn()
            moment()
            count = server.requests.size - before
        }
        return count
    }

    private companion object {
        const val THERE = 7

        /** Logging in, the room check, the download, the upload. */
        const val FEWEST_REQUESTS = 8
    }
}
