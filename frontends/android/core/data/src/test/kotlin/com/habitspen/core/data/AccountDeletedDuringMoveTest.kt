package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The account goes while a guest's data is on its way there: the guest keeps everything (04c §2.3). */
public class AccountDeletedDuringMoveTest {

    @Test
    public fun `the account's rows go and the guest's stay`() {
        for (page in 1..4) deletedAt(page)
    }

    private fun deletedAt(page: Int): Unit = syncTest {
        val theirs = server.addAccount(EMAIL)
        for (number in 1..9) theirs.put(habitWire(id = uuid(number), name = "There $number", at = 5))
        server.pageRows = 3
        val phone = phone()
        phone.startAsGuest()
        val choice = phone.choice()
        server.meanwhile = { if (server.asked.count("POST /sync"::equals) == page) server.deleteAccount(EMAIL) }

        assertEquals(
            expected = LogInResult.Moving,
            actual = phone.store.account.finishGuestLogIn(choice, addPhoneData = true),
        )
        moment()

        val label = "page $page"
        assertEquals(expected = Mode.GUEST, actual = phone.snapshot.meta.mode, message = label)
        assertEquals(expected = SessionEnd.ACCOUNT_DELETED, actual = phone.snapshot.meta.sessionEnded, message = label)
        val names = phone.snapshot.habits.map { it.name }.toSet()
        assertEquals(expected = setOf("Read", "Swim"), actual = names, message = label)
        val main = assertNotNull(phone.snapshot.journals.singleOrNull { it.isMain }, label)
        val entries = phone.store.reads.journalRows()
        assertEquals(expected = 2, actual = entries.size, message = label)
        assertTrue(entries.all { it.journal == main.id }, label)
        assertNull(actual = phone.meta(MetaKey.USER_ID), message = label)
        assertNull(actual = phone.meta(MetaKey.GUEST_MOVE), message = label)
        assertNull(phone.sessions.read(), label)
        phone.assertShowsItsFile()

        phone.restart()
        assertEquals(expected = Mode.GUEST, actual = phone.snapshot.meta.mode, message = label)
        server.meanwhile = { }
        server.addAccount("new@example.com")
        assertEquals(expected = LogInResult.Moving, actual = phone.moveIn("new@example.com"))
        moment()
        val arrived = server.account("new@example.com")
        assertEquals(expected = listOf("Read", "Swim"), actual = arrived.habitNames, message = label)
        assertEquals(expected = listOf("First", "Second"), actual = arrived.titles, message = label)
    }
}
