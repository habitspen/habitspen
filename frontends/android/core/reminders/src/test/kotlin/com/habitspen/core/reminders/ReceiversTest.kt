package com.habitspen.core.reminders

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import com.habitspen.core.data.HabitEdit
import com.habitspen.core.model.RoutineSound
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.time.LocalTime

private const val EXACT_ALLOWED = "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
private val TWO: LocalTime = LocalTime.of(14, 0)

/** What happens when an alarm comes, and what sets the alarms again (stage-d-reminders.md §3.5, §3.6). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ReminderTestApp::class, shadows = [CountingAlarms::class])
public class ReceiversTest {

    private fun reminderTest(body: suspend TestScope.(ReminderWorld) -> Unit) = runTest {
        ReminderWorld(this).use { body(it) }
    }

    @Test
    public fun `a Routine's alarm shows its words and is set for next week`() = reminderTest { world ->
        world.start()
        val habits = (1..5).map { world.addHabit("Habit $it") }.toSet()
        val key = "routine:${world.addRoutine("Evening", TWO, RoutineSound.MARIMBA, habits).value}:2"
        world.clock.setDateTime(TODAY, TWO)
        world.ring(key)

        assertEquals(listOf("Evening" to "Habit 1, Habit 2, Habit 3 + 2 more"), world.shown())
        assertEquals(
            "routine_v1_marimba_pulse",
            world.notifications.activeNotifications.single().notification.channelId,
        )
        assertEquals("2026-12-29T14:00", world.set()[key])
    }

    @Test
    public fun `it rings in a process that has never seen the habits`() = reminderTest { world ->
        world.start()
        val key = "habit:${world.addHabit("Read", reminder = TWO).value}:2"
        world.clock.setDateTime(TODAY, TWO)
        world.newProcess()
        world.ring(key)

        assertEquals(listOf("Read" to "Time for your habit."), world.shown())
        assertEquals("2026-12-29T14:00", world.set()[key])
        assertTrue(world.file.readText().contains(key))
    }

    @Test
    public fun `an alarm that comes a moment early isn't set for the same day again`() = reminderTest { world ->
        world.start()
        val key = "habit:${world.addHabit("Read", reminder = TWO).value}:2"
        world.clock.setDateTime(TODAY, LocalTime.of(13, 59, 59))
        world.ring(key)

        assertEquals("2026-12-29T14:00", world.set()[key])
    }

    @Test
    public fun `one that is no longer planned stays quiet`() = reminderTest { world ->
        world.start()
        val read = world.addHabit("Read", reminder = TWO)
        val late = shadowOf(world.alarms).scheduledAlarms.single().sends
        val words = Intent(shadowOf(late).savedIntent)
        world.store.habits.archive(read, today = TODAY)
        world.settle()

        world.app.sendBroadcast(words)
        shadowOf(Looper.getMainLooper()).idle()
        world.settle()

        assertEquals(emptyList<Pair<String, String>>(), world.shown())
        assertEquals(emptyMap<String, String>(), world.set())
    }

    @Test
    public fun `a tap opens the app with the habit's words`() = reminderTest { world ->
        val launcher = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(world.app.packageName)
        val activity = ComponentName(world.app, "com.habitspen.app.MainActivity")
        shadowOf(world.app.packageManager).addActivityIfNotPresent(activity)
        shadowOf(world.app.packageManager)
            .addIntentFilterForActivity(
                activity,
                IntentFilter(launcher.action).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
            )
        world.start()
        val read = world.addHabit("Read", reminder = TWO)
        world.ring("habit:${read.value}:2")

        val tap = shadowOf(world.notifications.activeNotifications.single().notification.contentIntent)
        assertTrue(tap.isActivity)
        assertEquals("habit:${read.value}", tap.savedIntent.getStringExtra(ReminderTap.EXTRA))
        assertEquals(activity, tap.savedIntent.component)
    }

    @Test
    public fun `each of Android's events sets everything anew`() = reminderTest { world ->
        world.start()
        val read = world.addHabit("Read", reminder = TWO)
        val events = listOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            EXACT_ALLOWED,
        )
        for (event in events) {
            world.newProcess()
            val calls = CountingAlarms.calls
            world.send(event)
            assertEquals(event, calls + 1, CountingAlarms.calls)
        }
        assertEquals(setOf("habit:${read.value}:2"), world.set().keys)
    }

    @Test
    public fun `a given permission makes them exact`() = reminderTest { world ->
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        world.start()
        world.addHabit("Read", reminder = TWO)
        assertEquals(emptySet<String>(), CountingAlarms.exact)

        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        world.send(EXACT_ALLOWED)

        assertEquals(world.set().keys, CountingAlarms.exact)
    }

    @Test
    public fun `a store that doesn't open in time ends the broadcast, and the work goes on`() = reminderTest { world ->
        var isDone = false
        world.reminders.setAnew { isDone = true }
        world.settle()
        assertFalse(isDone)
        advanceTimeBy(8_001)
        world.settle()
        assertTrue(isDone)

        world.start()
        world.addHabit("Read", reminder = TWO)
        assertEquals(1, world.set().size)
    }

    @Test
    public fun `a broadcast without a reminder's words is ignored`() = reminderTest { world ->
        assertNull(ringNoticeOf(alarmIntent(world.app, "habit:a:1")))
        world.start()
        world.send("com.habitspen.unknown")

        assertEquals(0, CountingAlarms.calls)
    }

    @Test
    public fun `a changed name reaches the notification`() = reminderTest { world ->
        world.start()
        val read = world.addHabit("Read", reminder = TWO)
        world.store.habits.save(id = read, edit = HabitEdit(name = "پڑھنا"), today = TODAY)
        world.settle()
        world.ring("habit:${read.value}:2")

        assertEquals(listOf("پڑھنا" to "Time for your habit."), world.shown())
    }
}
