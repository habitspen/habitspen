package com.habitspen.core.data

import com.habitspen.core.database.SyncKey
import com.habitspen.core.database.SyncedTable
import com.habitspen.core.syncprotocol.DatabaseWire
import com.habitspen.core.syncprotocol.HabitWire
import com.habitspen.core.syncprotocol.RejectionWire
import com.habitspen.core.syncprotocol.SyncReply
import com.habitspen.core.syncprotocol.SyncRequest
import com.habitspen.core.syncprotocol.WireJson
import com.habitspen.core.testing.FakeAnswer
import com.habitspen.core.testing.FakeRequest
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Changes the server doesn't take (SY-03), and an account that is full (C17). */
public class RefusedRowsTest {

    @Test
    public fun `a refused habit goes with its log, and the person is told`(): Unit = syncTest {
        val phone = signedInPhone()
        server.refuse = { row -> "Names can't be empty".takeIf { row is HabitWire && row.name == "Bad" } }
        val bad = phone.addHabit("Bad")
        phone.store.logEntry(bad.id, bad.startDate, value = 100).saved()
        phone.addHabit("Good")
        moment()

        assertEquals(expected = listOf("Good"), actual = phone.snapshot.habits.map { it.name })
        assertTrue(phone.snapshot.logs.isEmpty())
        assertEquals(
            expected = "2 changes couldn't be saved on the server: Names can't be empty.",
            actual = phone.status.refused,
        )
        phone.assertShowsItsFile()

        phone.addHabit("Another")
        moment()
        assertNotNull(phone.status.refused)
        phone.store.sync.dismissRefused()
        moment()
        assertNull(phone.status.refused)
    }

    @Test
    public fun `the note goes with a sync asked for by hand`(): Unit = syncTest {
        val phone = signedInPhone()
        server.refuse = { row -> "No".takeIf { row is HabitWire && row.name == "Bad" } }
        phone.addHabit("Bad")
        moment()
        assertNotNull(phone.status.refused)

        phone.store.sync.syncNow()

        assertNull(phone.status.refused)
    }

    @Test
    public fun `the server's copy takes the place of a refused change`(): Unit = syncTest {
        val phone = signedInPhone()
        val habit = phone.addHabit("Read")
        moment()
        server.refuse = { row -> "No".takeIf { row is HabitWire && row.name == "Bad" } }
        clock.advance(Duration.ofSeconds(1))
        phone.store.applyTurn {
            habits.put(habit = habit.copy(name = "Bad", updatedAt = clock.millis()), dirty = true)
        }
        moment()

        assertEquals(expected = "Read", actual = phone.snapshot.habits.single().name)
        assertEquals(expected = 0, actual = phone.waiting())
    }

    @Test
    public fun `a full account loses nothing, and the rest goes on syncing`(): Unit = syncTest {
        server.addAccount(EMAIL).put(habitWire(id = uuid(1), name = "There", at = 5))
        server.maxHabits = 2
        val phone = signedInPhone()
        phone.addHabit("Fits")
        moment()
        val over = phone.addHabit("Over")
        phone.store.logEntry(over.id, over.startDate, value = 100).saved()
        moment()

        assertEquals(expected = setOf("There", "Fits", "Over"), actual = phone.snapshot.habits.map { it.name }.toSet())
        assertEquals(expected = 1, actual = phone.snapshot.logs.size)
        assertEquals(
            expected = listOf("Your account is full: 1 habit is only on this phone."),
            actual = phone.status.onlyOnThisPhone,
        )
        assertNull(phone.status.refused)
        assertEquals(expected = 2, actual = phone.waiting())

        phone.store.setDayNote(over.startDate, "rain").saved()
        val refusals = server.refusals.size
        moment()
        assertEquals(expected = 1, actual = account.dayNotes.size)
        assertEquals(expected = refusals, actual = server.refusals.size)
    }

    @Test
    public fun `what a full account had no room for goes up once there is room`(): Unit = syncTest {
        server.addAccount(EMAIL)
        server.maxHabits = 1
        val phone = signedInPhone()
        val there = phone.addHabit("There")
        moment()
        val over = phone.addHabit("Over")
        phone.store.logEntry(over.id, over.startDate, value = 100).saved()
        moment()
        assertEquals(expected = 1, actual = account.habits.size)

        clock.advance(Duration.ofSeconds(1))
        phone.store.habits.delete(there.id).saved()
        moment()

        assertEquals(expected = listOf("Over"), actual = account.habits.map { it.name })
        assertEquals(expected = 1, actual = account.entries.count { !it.deleted })
        assertTrue(phone.status.onlyOnThisPhone.isEmpty())
        assertEquals(expected = 0, actual = phone.waiting())
    }

    @Test
    public fun `sync now and a restart try again`(): Unit = syncTest {
        server.addAccount(EMAIL)
        server.maxHabits = 0
        val phone = signedInPhone()
        phone.addHabit("Read")
        moment()
        server.maxHabits = 1
        assertTrue(phone.store.sync.syncNow())
        assertEquals(expected = 1, actual = account.habits.size)

        phone.addHabit("Swim")
        moment()
        server.maxHabits = 2
        phone.restart()
        moment()
        assertEquals(expected = 2, actual = account.habits.size)
    }

    @Test
    public fun `a habit keeps the Routine and Group that had no room`(): Unit = syncTest {
        val phone = signedInPhone()
        var isFull = true
        server.answerInstead = { request -> if (isFull) refusingRoutine(request) else null }
        phone.store.applyTurn {
            val at = clock.millis()
            putServerRow(routineWire(id = uuid(1), name = "Morning", at = at))
            putServerRow(
                habitWire(
                    id = uuid(2),
                    name = "Read",
                    at = at,
                ).copy(categoryId = uuid(1), categoryIds = listOf(uuid(1))),
            )
            sync.resendEverything()
        }
        phone.store.sync.syncNow()
        moment()
        assertEquals(expected = 1, actual = phone.snapshot.habits.single().routineIds.size)
        assertEquals(
            expected = listOf("Your account is full: 1 routine is only on this phone."),
            actual = phone.status.onlyOnThisPhone,
        )

        isFull = false
        assertTrue(phone.store.sync.syncNow())

        assertEquals(expected = listOf(uuid(1)), actual = account.habits.single().categoryIds)
        assertEquals(expected = 1, actual = phone.snapshot.habits.single().routineIds.size)
        assertEquals(expected = false, actual = phone.state(SyncKey(SyncedTable.HABITS, uuid(2)))?.unsent)
    }

    @Test
    public fun `a new habit keeps the link when only its copied Routine has a taken ID`(): Unit = syncTest {
        val phone = signedInPhone()
        var first = true
        server.answerInstead = { request ->
            if (first) refusingRoutine(request, reason = "not_found")?.also { first = false } else null
        }
        val routine = phone.store.routines.add(NewRoutine(name = "Morning"), emptySet()).saved()
        val habit = phone.addHabit("Read")
        phone.store.applyTurn {
            habits.put(habit = habit.copy(routineIds = listOf(routine.id)), dirty = true)
        }
        moment()

        val newId = phone.snapshot.routines.single().id
        assertTrue(newId != routine.id)
        assertEquals(expected = listOf(newId), actual = phone.snapshot.habits.single().routineIds)
        assertEquals(expected = listOf(newId.value), actual = account.habits.single().categoryIds)
        assertEquals(expected = 0, actual = phone.waiting())
        assertNull(phone.status.refused)
    }

    @Test
    public fun `if the fresh ID is refused too, stop with the copy still on the phone`(): Unit = syncTest {
        val phone = signedInPhone()
        var replies = 0
        server.answerInstead = { request -> refusingRoutine(request, reason = "not_found")?.also { replies++ } }

        phone.store.routines.add(NewRoutine(name = "Morning"), emptySet()).saved()
        moment()

        assertEquals(expected = 2, actual = replies)
        assertEquals(expected = "Morning", actual = phone.snapshot.routines.single().name)
        assertEquals(expected = 1, actual = phone.waiting())
        assertNotNull(phone.status.problem)
        server.answerInstead = { null }
        assertTrue(phone.store.sync.syncNow())
        assertEquals(expected = 0, actual = phone.waiting())
    }

    /** As the real server: the Routine is refused, the habit saved without it and sent back so. */
    private fun SyncWorld.refusingRoutine(request: FakeRequest, reason: String = "quota"): FakeAnswer? {
        if (request.asked != "POST /sync") return null
        val asked = WireJson.reading.decodeFromString(SyncRequest.serializer(), request.body)
        if (asked.changes.routines.isEmpty()) return null
        val habits = asked.changes.habits.map { it.copy(categoryId = null, categoryIds = emptyList(), known = false) }
        habits.forEach(account::put)
        val reply = SyncReply(
            cursor = asked.cursor,
            database = DatabaseWire(id = server.databaseId, afterRestore = "resend"),
            changes = asked.changes.copy(routines = emptyList(), habits = habits),
            rejected = listOf(
                RejectionWire(table = "categories", index = 0, reason = reason, message = "Full", server = null),
            ),
        )
        return FakeAnswer(status = 200, body = WireJson.writing.encodeToString(SyncReply.serializer(), reply))
    }
}
