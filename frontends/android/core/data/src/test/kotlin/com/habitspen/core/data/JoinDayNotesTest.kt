package com.habitspen.core.data

import com.habitspen.core.syncprotocol.DayNoteWire
import kotlin.test.Test
import kotlin.test.assertEquals

/** A day with a note on the phone and in the account (`joinRemoteDayNote`). */
public class JoinDayNotesTest {

    private fun joined(account: String, phone: String, expected: String, deleted: Boolean = false): Unit = syncTest {
        server.addAccount(EMAIL).put(DayNoteWire(day = "$GUEST_DAY", note = account, updatedAt = 5, deleted = deleted))
        val there = phone()
        there.store.startGuest().saved()
        there.addHabit("Read")
        there.store.setDayNote(GUEST_DAY, phone).saved()

        there.moveIn()
        moment()

        val label = "$account + $phone"
        assertEquals(expected = expected, actual = this.account.dayNotes.single().note, message = label)
        assertEquals(expected = 0, actual = there.waiting(), message = label)
        there.assertShowsItsFile()
    }

    @Test
    public fun `both are kept, the account's first`() {
        joined(account = "rain", phone = "sunny", expected = "rain\n\nsunny")
    }

    @Test
    public fun `the same words aren't written twice`() {
        joined(account = "rain, then sunny", phone = "sunny", expected = "rain, then sunny")
    }

    @Test
    public fun `a note deleted in the account doesn't come back`() {
        joined(account = "", phone = "sunny", expected = "sunny", deleted = true)
    }

    @Test
    public fun `both together are cut at 5,000 whole characters`() {
        val long = "\uD83D\uDE00".repeat(4_997)
        joined(account = long, phone = "sunny", expected = "$long\n\ns")
    }
}
