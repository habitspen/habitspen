package com.habitspen.core.data

import com.habitspen.core.model.Entry
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val DAYS = 900

/** Refused rows, long histories and restored servers, against a real one (SY-04, SY-06, SY-08). */
public class RoundsLiveTest {
    @Test
    public fun `a row the server refuses is dropped, and the rest syncs`(): Unit = liveTest {
        val a = signedInPhone()
        val habit = a.addHabit("Refused")
        a.store.logEntry(habit.id, yesterday, value = 100).saved()
        // A wrong clock on the phone: a day years ahead.
        val ahead = LocalDate.of(2030, 1, 1)
        a.store.logEntry(habit.id, ahead, value = 100).saved()

        a.sync()
        assertEquals(expected = 0, actual = a.waiting())
        assertNull(a.valueOf(habit, ahead))
        assertEquals(expected = 100, actual = a.valueOf(habit, yesterday))
        assertTrue("That day is in the future" in a.status.refused.orEmpty(), "${a.status}")
        assertEquals(expected = listOf("$yesterday"), actual = a.serverEntries(habit).map { it.text("day") })

        // Never sent again. A round by itself leaves the note until it is read; "Sync now" clears it.
        val before = a.status.lastSyncedAt
        a.store.sync.appOpened()
        eventually("a round by itself ends") { !a.status.running && a.status.lastSyncedAt != before }
        assertTrue("That day is in the future" in a.status.refused.orEmpty(), "${a.status}")
        a.sync()
        assertNull(a.status.refused)
        a.store.habits.delete(habit.id).saved()
        a.sync()
    }

    @Test
    public fun `a big first sync comes down in pages and goes up in parts`(): Unit = liveTest {
        val mail = "big.sync@example.com"
        simulate("account", mail)
        val a = signedInPhone(address = mail, secret = THROWAWAY)
        // Off the network until everything is logged, as after a long flight.
        val habits = HabitKind.entries.map { kind ->
            a.addHabit("Big ${kind.wire}", start = today.minusDays(1000)) { copy(kind = kind) }
        }
        a.write {
            for (habit in habits) {
                for (back in 1..DAYS) {
                    val value = if (habit.kind == HabitKind.PERCENT) back % 101 else 100
                    entries.put(
                        entry = Entry(
                            habitId = habit.id,
                            day = today.minusDays(back.toLong()),
                            value = value,
                            updatedAt = clock.millis(),
                        ),
                        dirty = true,
                    )
                }
            }
        }
        a.sync()
        assertEquals(expected = 0, actual = a.waiting())

        // A new phone gets everything, page by page, in one round.
        val b = signedInPhone(address = mail, secret = THROWAWAY)
        for (habit in habits) {
            assertEquals(expected = a.snapshot.logs.getValue(habit.id), actual = b.snapshot.logs.getValue(habit.id))
        }
        assertEquals(expected = a.snapshot.habitStats(today), actual = b.snapshot.habitStats(today))
        val percent = habits.single { it.kind == HabitKind.PERCENT }
        val server = b.get("/stats/habits?today=$today").jsonArray.map { it.jsonObject }
        assertEquals(
            expected = server.single { it.text("habit_id") == percent.id.value }.text("rate_30").toDouble(),
            actual = b.snapshot.habitStats(today).getValue(percent.id).rate30,
        )
    }

    @Test
    public fun `a server put back to an earlier time, only what wasn't sent is kept`(): Unit = liveTest {
        val a = signedInPhone()
        val kept = a.addHabit("Before the backup")
        a.sync()
        simulate("snapshot")
        val undone = a.addHabit("Undone by the restore")
        a.sync()
        simulate("restore", "discard")
        a.store.logEntry(kept.id, yesterday, value = 100).saved()

        a.sync()
        assertNull(a.habit(undone.id.value))
        assertNotNull(a.habit(kept.id.value))
        assertEquals(expected = 0, actual = a.waiting())
        val onServer = a.serverHabits().keys
        assertContains(onServer, "Before the backup")
        assertEquals(expected = false, actual = "Undone by the restore" in onServer)
        assertEquals(expected = 1, actual = a.serverEntries(kept).size)
    }

    @Test
    public fun `a server restored after it was lost, the phones send back what it lacks`(): Unit = liveTest {
        val a = signedInPhone()
        simulate("snapshot")
        val lost = a.addHabit("Lost with the server") {
            copy(kind = HabitKind.PERCENT, importance = Importance.HIGH)
        }
        a.store.logEntry(lost.id, yesterday, value = 70, note = "last minute").saved()
        a.sync()
        simulate("restore", "resend")
        assertEquals(expected = false, actual = lost.name in a.serverHabits())

        a.sync()
        assertEquals(expected = "3", actual = a.serverHabits().getValue(lost.name).text("weight"))
        val entry = a.serverEntries(lost).single()
        assertEquals(expected = "70" to "last minute", actual = entry.text("value") to entry.text("note"))
        assertEquals(expected = "last minute", actual = signedInPhone().store.entryNote(lost.id, yesterday))
    }

    private fun LiveWorld.Phone.valueOf(habit: Habit, day: LocalDate): Int? =
        snapshot.dayView(day).items.singleOrNull { it.habit.id == habit.id }?.value

    private suspend fun LiveWorld.Phone.serverEntries(habit: Habit) =
        get("/habits/${habit.id.value}/entries").jsonArray.map { it.jsonObject }
}
