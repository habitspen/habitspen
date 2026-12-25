package com.habitspen.core.data

import com.habitspen.core.database.EntryRow
import com.habitspen.core.database.MetaKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.syncprotocol.DayNoteWire
import com.habitspen.core.syncprotocol.JournalEntryWire
import com.habitspen.core.syncprotocol.JournalWire
import com.habitspen.core.syncprotocol.PromptWire
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val DAY = "2026-06-10"

/** One round, step by step, and the server's special answers (SY-01, SY-04). */
public class SyncRoundTest {

    @Test
    public fun `every kind of record reaches a second phone as it is`(): Unit = syncTest {
        val now = clock.millis()
        val first = signedInPhone()
        val main = account.journals.single { it.isMain }.id
        listOf(
            routineWire(
                id = uuid(1),
                name = "Morning",
                at = now,
            ).copy(startTime = "07:00", endTime = "08:00", weekdays = 31),
            groupWire(id = uuid(2), name = "Health", at = now),
            habitWire(id = uuid(3), name = "Read", at = now).copy(
                categoryId = uuid(1),
                categoryIds = listOf(uuid(1)),
                groupId = uuid(2),
                description = "ten pages",
                reminderTime = "07:30",
                weight = 3,
            ),
            entryWire(habit = uuid(3), day = DAY, value = 100, at = now).copy(note = "good"),
            DayNoteWire(day = DAY, note = "rain", updatedAt = now),
            JournalWire(id = uuid(4), name = "Work", updatedAt = now),
            PromptWire(id = uuid(5), text = "What went well?", updatedAt = now),
            JournalEntryWire(
                id = uuid(6),
                journalId = main,
                day = DAY,
                entryAt = now,
                title = "A day",
                body = "words",
                mood = "good",
                tags = listOf("work"),
                habitId = uuid(3),
                categoryId = uuid(1),
                updatedAt = now,
            ),
        ).forEach(account::put)
        assertTrue(first.store.sync.syncNow())
        val second = signedInPhone()

        assertEquals(expected = first.snapshot.habits, actual = second.snapshot.habits)
        assertEquals(expected = first.snapshot.logs, actual = second.snapshot.logs)
        assertEquals(expected = first.snapshot.routines, actual = second.snapshot.routines)
        assertEquals(expected = first.snapshot.groups, actual = second.snapshot.groups)
        assertEquals(expected = first.snapshot.journals, actual = second.snapshot.journals)
        assertEquals(expected = first.snapshot.prompts, actual = second.snapshot.prompts)
        assertEquals(expected = first.store.reads.journalRows(), actual = second.store.reads.journalRows())
        assertEquals(expected = 1, actual = second.store.reads.journalEntriesOf(HabitId(uuid(3))).size)
        second.assertShowsItsFile()
    }

    @Test
    public fun `ticks, edits and deletions go both ways`(): Unit = syncTest {
        val first = signedInPhone()
        val second = signedInPhone()
        val habit = first.addHabit("Read")
        val today = habit.startDate
        first.store.logEntry(habit.id, today, value = 100).saved()
        moment(2.minutes)
        assertEquals(expected = listOf(habit.id), actual = second.snapshot.habits.map { it.id })
        assertEquals(expected = first.snapshot.logs, actual = second.snapshot.logs)

        clock.advance(Duration.ofMinutes(1))
        second.store.clearEntry(habit.id, today).saved()
        moment(2.minutes)
        assertTrue(first.snapshot.logs.isEmpty())

        clock.advance(Duration.ofMinutes(1))
        first.store.habits.delete(habit.id).saved()
        moment(2.minutes)
        assertTrue(second.snapshot.habits.isEmpty())
        first.assertShowsItsFile()
        second.assertShowsItsFile()
    }

    @Test
    public fun `a habit of every type is deleted on both sides`(): Unit = syncTest {
        val phone = signedInPhone()
        for (kind in HabitKind.entries) phone.store.addTestHabit(kind.wire, kind = kind)
        moment()
        assertEquals(expected = HabitKind.entries.size, actual = account.habitNames.size)

        for (habit in phone.snapshot.habits) phone.store.habits.delete(habit.id).saved()
        moment()

        assertEquals(expected = emptyList(), actual = account.habitNames)
        assertNull(phone.status.refused)
    }

    @Test
    public fun `the newer change wins, and one made during the request stays`(): Unit = syncTest {
        val phone = signedInPhone()
        val habit = phone.addHabit("Read")
        moment()
        server.latency = 1.seconds
        account.put(account.habits.single().copy(name = "Read more", updatedAt = clock.millis() + 10))
        server.meanwhile = {
            server.meanwhile = { }
            clock.advance(Duration.ofSeconds(1))
            phone.store.logEntry(habit.id, habit.startDate, value = 100).saved()
        }

        assertTrue(phone.store.sync.syncNow())

        assertEquals(expected = "Read more", actual = phone.snapshot.habits.single().name)
        assertEquals(expected = 1, actual = phone.snapshot.logs.size)
        moment(5.seconds)
        assertEquals(expected = 1, actual = account.entries.size)
        assertEquals(expected = 0, actual = phone.waiting())
    }

    @Test
    public fun `many rows go up and come down in parts`(): Unit = syncTest {
        val now = clock.millis()
        val phone = signedInPhone()
        val habit = phone.addHabit("Read")
        phone.store.applyTurn {
            for (number in 0L until 1_200L) {
                val day = habit.startDate.minusDays(number)
                val row = EntryRow(habitId = habit.id.value, day = "$day", value = 100, updatedAt = now)
                entries.put(row = row, dirty = true)
            }
        }
        moment()

        assertEquals(expected = 1_200, actual = account.entries.size)
        assertEquals(expected = 0, actual = phone.waiting())
        assertTrue(server.writes.values.all { it == 1 })
        server.pageRows = 700
        val second = signedInPhone()
        assertEquals(expected = phone.snapshot.logs, actual = second.snapshot.logs)
        assertEquals(expected = 0, actual = second.waiting())
        assertNull(second.meta(MetaKey.INITIAL_SYNC))
    }

    @Test
    public fun `the first download shows what is there at most once a second`(): Unit = syncTest {
        val now = clock.millis()
        server.addAccount(EMAIL)
        for (number in 1..40) account.put(habitWire(id = uuid(number), name = "Habit $number", at = now))
        server.pageRows = 5
        server.latency = 1.seconds
        val phone = phone()
        phone.logIn()
        val seen = LinkedHashSet<Int>()
        repeat(12) {
            moment(1.seconds)
            seen.add(phone.snapshot.habits.size)
        }
        // The clock stood still, so nothing was due until a person did something or the end came.
        assertEquals(expected = setOf(0, 40), actual = seen)
        assertEquals(expected = 40, actual = phone.snapshot.habits.size)
        phone.assertShowsItsFile()
    }

    @Test
    public fun `a tick during the first download is seen at once, with all that came`(): Unit = syncTest {
        val now = clock.millis()
        server.addAccount(EMAIL)
        for (number in 1..20) account.put(habitWire(id = uuid(number), name = "Habit $number", at = now))
        server.pageRows = 5
        server.latency = 1.seconds
        val phone = phone()
        phone.logIn()
        moment(4.seconds)
        assertTrue(phone.status.firstDownload && phone.status.downloadedRows > 0)

        phone.store.logEntry(HabitId(uuid(1)), LocalDate.of(2026, 6, 10), value = 100).saved()

        assertTrue(phone.snapshot.habits.isNotEmpty())
        assertEquals(expected = 1, actual = phone.snapshot.logs.size)
        moment(20.seconds)
        assertEquals(expected = 1, actual = account.entries.size)
    }

    @Test
    public fun `a server put back from a backup gets everything the phone has`(): Unit = syncTest {
        val phone = signedInPhone()
        phone.addHabit("Read")
        moment()
        server.backUp()
        phone.addHabit("Swim")
        moment()
        server.restore("resend")
        assertEquals(expected = 1, actual = account.habits.size)

        assertTrue(phone.store.sync.syncNow())

        assertEquals(expected = 2, actual = account.habits.size)
        assertEquals(expected = 2, actual = phone.snapshot.habits.size)
        assertEquals(expected = server.databaseId, actual = phone.meta(MetaKey.DATABASE_ID))
        assertEquals(expected = 0, actual = phone.waiting())
    }

    @Test
    public fun `a server taken back on purpose keeps only what was never sent`(): Unit = syncTest {
        val phone = signedInPhone()
        phone.addHabit("Read")
        moment()
        server.backUp()
        phone.addHabit("Swim")
        moment()
        server.online = false
        phone.addHabit("Run")
        moment()
        server.online = true
        server.restore("discard")

        assertTrue(phone.store.sync.syncNow())

        assertEquals(expected = setOf("Read", "Run"), actual = phone.snapshot.habits.map { it.name }.toSet())
        assertEquals(expected = setOf("Read", "Run"), actual = account.habits.map { it.name }.toSet())
        phone.assertShowsItsFile()
    }

    @Test
    public fun `a phone that was away too long loses what was deleted meanwhile and nothing else`(): Unit = syncTest {
        val phone = signedInPhone()
        val gone = phone.addHabit("Gone")
        phone.addHabit("Read")
        moment()
        server.online = false
        phone.addHabit("New")
        moment()
        server.online = true
        account.put(
            account.habits.single { it.id == gone.id.value }.copy(deleted = true, updatedAt = clock.millis() + 9),
        )
        account.forgetDeletions()

        assertTrue(phone.store.sync.syncNow())

        assertEquals(expected = setOf("Read", "New"), actual = phone.snapshot.habits.map { it.name }.toSet())
        assertEquals(expected = setOf("Read", "New"), actual = account.habits.map { it.name }.toSet())
        assertNull(phone.meta(MetaKey.FRESH_START))
        phone.assertShowsItsFile()
    }

    @Test
    public fun `a server that keeps changing its mind doesn't keep the phone busy`(): Unit = syncTest {
        val phone = signedInPhone()
        phone.addHabit("Read")
        moment()
        server.meanwhile = { server.restore("resend") }
        server.backUp()

        assertEquals(expected = false, actual = phone.store.sync.syncNow())

        assertEquals(expected = "Sync failed unexpectedly.", actual = phone.status.problem)
        assertEquals(expected = 1, actual = phone.snapshot.habits.size)
        server.meanwhile = { }
        assertTrue(phone.store.sync.syncNow())
    }

    @Test
    public fun `the count of what waits follows ticks and uploads`(): Unit = syncTest {
        val phone = signedInPhone()
        val counts = ArrayList<Int>()
        val watching = scope.backgroundScope.launchIn(phone, counts)
        moment()
        server.online = false
        phone.addHabit("Read")
        moment()
        server.online = true
        phone.store.sync.syncNow()
        moment()

        assertEquals(expected = listOf(0, 1, 0), actual = counts)
        watching.cancel()
    }
}

private fun CoroutineScope.launchIn(phone: SyncWorld.Phone, into: MutableList<Int>): Job =
    launch { phone.store.sync.pendingChanges.collect(into::add) }
