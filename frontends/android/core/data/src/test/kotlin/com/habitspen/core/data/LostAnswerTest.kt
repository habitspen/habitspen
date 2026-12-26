package com.habitspen.core.data

import com.habitspen.core.syncprotocol.SyncTable
import com.habitspen.core.testing.Fate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Any request of a round lost, before or after the server saved it: nothing is lost or doubled. */
public class LostAnswerTest {

    @Test
    public fun `each request of a round may be lost`() {
        for (lost in listOf(Fate.LOST_ON_THE_WAY, Fate.ANSWER_LOST)) {
            for (number in 0 until REQUESTS) losing(number, lost)
        }
    }

    @Test
    public fun `a lost answer after an ID collision never creates a second copy`(): Unit = syncTest {
        server.addAccount(EMAIL)
        val phone = phone()
        phone.store.startGuest().saved()
        val habit = phone.addHabit("Read")
        phone.store.logEntry(habit.id, GUEST_DAY, value = 100).saved()
        server.addAccount("other@example.org").put(habitWire(id = habit.id.value, name = "Private", at = 5))
        server.fate = {
            if (server.refusals.isNotEmpty()) Fate.ANSWER_LOST else Fate.ANSWERED
        }

        assertEquals(expected = LogInResult.Moving, actual = phone.moveIn())
        moment()
        val copied = account.habits.single().id
        assertTrue(copied != habit.id.value)
        assertEquals(expected = copied, actual = phone.snapshot.habits.single().id.value)
        assertEquals(expected = 2, actual = phone.waiting())

        server.fate = { Fate.ANSWERED }
        phone.restart()
        moment()

        assertEquals(expected = copied, actual = account.habits.single().id)
        assertEquals(expected = copied, actual = account.entries.single().habitId)
        assertEquals(expected = 0, actual = phone.waiting())
        phone.assertShowsItsFile()
    }

    private fun losing(number: Int, lost: Fate): Unit = syncTest {
        val label = "$lost, request $number"
        server.addAccount(EMAIL)
        for (habit in 1..12) account.put(habitWire(id = uuid(habit), name = "Habit $habit", at = habit.toLong()))
        server.pageRows = 4
        val phone = phone()
        phone.logIn()
        val first = server.requests.size
        server.fate = { if (it.number == first + number) lost else Fate.ANSWERED }

        val habit = phone.addHabit("Read")
        phone.store.logEntry(habit.id, habit.startDate, value = 100).saved()
        moment()
        repeat(2) { phone.store.sync.syncNow() }
        moment()

        assertTrue(server.requests.size > first + number, label)
        assertEquals(expected = 13, actual = phone.snapshot.habits.size, message = label)
        assertEquals(expected = 13, actual = account.habits.size, message = label)
        assertEquals(expected = 1, actual = account.entries.size, message = label)
        assertEquals(expected = 0, actual = phone.waiting(), message = label)
        assertEquals(expected = 1, actual = account.rows(SyncTable.JOURNALS).size, message = label)
        phone.assertShowsItsFile()
    }

    private companion object {
        /** A first round of this size: the database's ID, the pages, the upload. */
        const val REQUESTS = 6
    }
}
