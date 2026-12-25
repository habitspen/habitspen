package com.habitspen.core.reminders

import android.os.Build
import com.habitspen.core.data.HabitEdit
import com.habitspen.core.data.WipeReason
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.WeekdayMask
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.util.ReflectionHelpers
import java.time.LocalTime
import java.time.ZoneId

private val EIGHT: LocalTime = LocalTime.of(8, 0)
private val TWO: LocalTime = LocalTime.of(14, 0)

/** The alarms follow the habits, and nothing else touches them (R-05, stage-d-reminders.md §3). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ReminderTestApp::class, shadows = [CountingAlarms::class])
public class RemindersTest {

    private fun reminderTest(body: suspend TestScope.(ReminderWorld) -> Unit) = runTest {
        ReminderWorld(this).use { body(it) }
    }

    @Test
    public fun `a habit's time and a Routine's become alarms, exact to the minute`() = reminderTest { world ->
        world.start()
        val read = world.addHabit("Read", reminder = TWO)
        val run = world.addHabit("Run", reminder = EIGHT)
        val evening = world.addRoutine("Evening", LocalTime.of(21, 0), RoutineSound.CHIME, setOf(read, run))

        assertEquals(
            mapOf(
                "habit:${read.value}:2" to "2026-12-22T14:00",
                "habit:${run.value}:2" to "2026-12-29T08:00",
                "routine:${evening.value}:2" to "2026-12-22T21:00",
            ),
            world.set(),
        )
        assertEquals(world.set().keys, CountingAlarms.exact)
    }

    @Test
    public fun `a tick, a note and a theme make no call to Android`() = reminderTest { world ->
        world.start()
        val read = world.addHabit("Read", reminder = TWO)
        val calls = CountingAlarms.calls

        world.store.logEntry(habit = read, day = TODAY, value = 100, note = "Good")
        world.store.setDayNote(day = TODAY, note = "A day")
        world.settle()

        assertEquals(calls, CountingAlarms.calls)
    }

    @Test
    public fun `only what differs is set again`() = reminderTest { world ->
        world.start()
        val read = world.addHabit("Read", reminder = TWO, days = WeekdayMask.EVERY_DAY)
        assertEquals(7, CountingAlarms.calls)
        val run = world.addHabit("Run", reminder = TWO)
        assertEquals(8, CountingAlarms.calls)

        world.store.habits.save(id = run, edit = HabitEdit(name = "Walk"), today = TODAY)
        world.settle()
        assertEquals(9, CountingAlarms.calls)

        world.store.habits.delete(read)
        world.settle()
        assertEquals(9, CountingAlarms.calls)
        assertEquals(setOf("habit:${run.value}:2"), world.set().keys)
    }

    @Test
    public fun `a new process sets everything anew`() = reminderTest { world ->
        world.start()
        val read = world.addHabit("Read", reminder = TWO)
        shadowOf(world.alarms).scheduledAlarms.toList().forEach { world.alarms.cancel(it.sends) }

        world.newProcess()
        world.reminders.start()
        world.reminders.start()
        world.settle()

        assertEquals(setOf("habit:${read.value}:2"), world.set().keys)
        assertEquals(2, CountingAlarms.calls)
    }

    @Test
    public fun `opening the app leaves a late alarm on its way for two hours`() = reminderTest { world ->
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        world.start()
        val key = "habit:${world.addHabit("Read", reminder = TWO).value}:2"
        assertEquals(emptySet<String>(), CountingAlarms.exact)

        world.clock.setDateTime(TODAY, LocalTime.of(14, 40))
        world.newProcess()
        world.reminders.start()
        world.settle()
        assertEquals("2026-12-22T14:00", world.set()[key])

        world.clock.setDateTime(TODAY, LocalTime.of(16, 0))
        world.newProcess()
        world.reminders.start()
        world.settle()
        assertEquals("2026-12-29T14:00", world.set()[key])
    }

    @Test
    public fun `an alarm Android has forgotten isn't waited for`() = reminderTest { world ->
        world.start()
        val key = "habit:${world.addHabit("Read", reminder = TWO).value}:2"
        // A forced stop takes the alarms and their intents.
        shadowOf(world.alarms).scheduledAlarms.toList().forEach {
            val operation = it.sends
            world.alarms.cancel(operation)
            operation.cancel()
        }
        world.clock.setDateTime(TODAY, LocalTime.of(14, 40))
        world.newProcess()
        world.reminders.start()
        world.settle()

        assertEquals("2026-12-29T14:00", world.set()[key])
    }

    @Test
    public fun `coming back sets them anew only for a new zone or permission`() = reminderTest { world ->
        world.start()
        val key = "habit:${world.addHabit("Read", reminder = TWO).value}:2"
        world.reminders.refresh()
        world.settle()
        assertEquals(1, CountingAlarms.calls)

        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        world.reminders.refresh()
        world.settle()
        assertEquals(2, CountingAlarms.calls)
        assertFalse(world.reminders.status().isOnTime)

        world.clock.setZone(ZoneId.of("Asia/Karachi"))
        world.reminders.refresh()
        world.settle()
        // Noon in London is five o'clock in Karachi: two o'clock is over there.
        assertEquals("2026-12-29T14:00", world.set()[key])
        assertEquals(3, CountingAlarms.calls)
    }

    @Test
    public fun `refused as exact, a reminder is set without`() = reminderTest { world ->
        world.start()
        CountingAlarms.refusesExact = true
        val read = world.addHabit("Read", reminder = TWO)

        assertEquals(setOf("habit:${read.value}:2"), world.set().keys)
        assertEquals(emptySet<String>(), CountingAlarms.exact)
        assertEquals(2, CountingAlarms.calls)
    }

    @Test
    public fun `refused altogether, it waits for the next visit`() = reminderTest { world ->
        world.start()
        CountingAlarms.refusesExact = true
        CountingAlarms.refusesAll = true
        val read = world.addHabit("Read", reminder = TWO)
        world.store.logEntry(habit = read, day = TODAY, value = 100)
        world.settle()
        assertEquals(2, CountingAlarms.calls)
        assertEquals(emptyMap<String, String>(), world.set())

        CountingAlarms.refusesExact = false
        world.reminders.refresh()
        world.settle()
        assertEquals(setOf("habit:${read.value}:2"), world.set().keys)
    }

    @Test
    public fun `two changes at once end in the second`() = reminderTest { world ->
        world.start()
        val read = world.addHabit("Read", reminder = TWO)
        world.store.habits.save(id = read, edit = HabitEdit(name = "One"), today = TODAY)
        world.store.habits.save(id = read, edit = HabitEdit(name = "Two"), today = TODAY)
        world.settle()
        world.ring("habit:${read.value}:2")

        assertEquals(listOf("Two" to "Time for your habit."), world.shown())
    }

    @Test
    public fun `deleting the guest's data takes alarms, notifications and the file away`() = reminderTest { world ->
        world.start()
        val read = world.addHabit("Read", reminder = TWO)
        world.ring("habit:${read.value}:2")
        assertTrue(world.file.exists())
        assertEquals(1, world.shown().size)

        world.store.wipe(WipeReason.DELETE_GUEST_DATA)
        world.settle()

        assertEquals(emptyMap<String, String>(), world.set())
        assertEquals(emptyList<Pair<String, String>>(), world.shown())
        assertFalse(world.file.exists())
    }

    @Test
    public fun `more than 450 are left out`() = reminderTest { world ->
        world.start()
        repeat(65) { world.addHabit("Habit $it", reminder = TWO, days = WeekdayMask.EVERY_DAY) }

        assertEquals(450, world.set().size)
    }

    @Test
    public fun `the permission is asked for once, and a no is remembered`() = reminderTest { world ->
        assertFalse(world.reminders.shouldAsk())
        shadowOf(world.notifications).setNotificationsEnabled(false)

        assertTrue(world.reminders.shouldAsk())
        assertFalse(world.reminders.shouldAsk())
        assertFalse(world.reminders.wasDenied)
        world.reminders.answered(allowed = false)
        assertTrue(world.reminders.wasDenied)
        assertFalse(world.reminders.status().isAllowed)
    }

    @Test
    public fun `before Android 13 there is nothing to ask`() = reminderTest { world ->
        shadowOf(world.notifications).setNotificationsEnabled(false)
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", Build.VERSION_CODES.S)

        assertFalse(world.reminders.shouldAsk())
    }
}
