package com.habitspen.core.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import com.habitspen.core.domain.routine.MAX_REMINDERS
import com.habitspen.core.domain.routine.RingKind
import com.habitspen.core.testing.MutableClock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import java.time.DayOfWeek
import java.time.LocalTime

private const val DAYS = 7
private const val ODD_ID = "habit:an id\nwith a break: %20:2"

/** The list of alarms on the phone (stage-d-reminders.md §3.4). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ReminderTestApp::class, shadows = [CountingAlarms::class])
public class AlarmBookTest {
    private val context = RuntimeEnvironment.getApplication()
    private val clock = MutableClock(date = TODAY, time = LocalTime.NOON)
    private val file = File(context.noBackupFilesDir, "reminders.txt")

    private fun notice(target: String, weekday: DayOfWeek = TODAY.dayOfWeek): RingNotice = RingNotice(
        target = target,
        weekday = weekday,
        time = LocalTime.of(14, 0),
        title = "Read",
        body = "Time for your habit.",
        ring = RingKind.Habit,
    )

    private fun keys(): Set<String> = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .map { keyOf(it.sends) }.toSet()

    @Before
    public fun allowExact() {
        CountingAlarms.startAnew()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After
    public fun removeFile() {
        file.delete()
    }

    @Test
    public fun `another process finds what was set, whatever the ID looks like`() {
        AlarmBook(context, clock).apply(listOf(notice("habit:a"), notice(ODD_ID.removeSuffix(":2"))))
        assertEquals(setOf("habit:a:2", ODD_ID), keys())

        AlarmBook(context, clock).apply(listOf(notice("habit:a")))
        assertEquals(setOf("habit:a:2"), keys())
        assertEquals("${clock.instant().plusSeconds(7_200).toEpochMilli()} exact habit:a:2\n", file.readText())
    }

    /** As many as the plan allows, ringing every day. */
    private fun fullSet(name: String): List<RingNotice> = (0 until MAX_REMINDERS).map {
        notice(target = "habit:$name${it / DAYS}", weekday = DayOfWeek.of(it % DAYS + 1))
    }

    @Test
    public fun `one full set in place of another is set whole`() {
        val book = AlarmBook(context, clock)
        book.apply(fullSet("old"))
        val new = fullSet("new")
        book.apply(new)

        assertEquals(new.map { it.key }.toSet(), keys())
        assertFalse(book.isOutdated())
    }

    @Test
    public fun `an update retires the preview alarm before setting its replacement`() {
        val alarm = notice("habit:previous")
        val whenDue = clock.instant().plusSeconds(7_200).toEpochMilli()
        file.writeText("$whenDue exact ${alarm.key}\n")
        val old = alarm.toIntent(context).setData(alarmIntent(context, alarm.key, legacy = true).data)
        val operation = PendingIntent.getBroadcast(context, 0, old, PendingIntent.FLAG_IMMUTABLE)
        val manager = context.getSystemService(AlarmManager::class.java)
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenDue, operation)

        val book = AlarmBook(context, clock)
        book.forget(afterUpdate = true)
        book.apply(listOf(alarm))

        val remaining = shadowOf(manager).scheduledAlarms.single().sends
        assertEquals(alarm.key, keyOf(remaining))
        assertFalse(shadowOf(remaining).savedIntent.data == old.data)
    }

    @Test
    public fun `the alarm address Android logs contains no habit ID`() {
        val alarm = notice("habit:private-id")
        AlarmBook(context, clock).apply(listOf(alarm))

        val sent = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.single().sends
        val intent = shadowOf(sent).savedIntent
        assertEquals(alarm, ringNoticeOf(intent))
        assertFalse(intent.data?.schemeSpecificPart.orEmpty().contains("private-id"))
    }

    @Test
    public fun `no name is written down`() {
        AlarmBook(context, clock).apply(listOf(notice("habit:a")))

        assertTrue("Read" !in file.readText())
    }

    @Test
    public fun `torn, empty and foreign lines are skipped`() {
        AlarmBook(context, clock).apply(listOf(notice("habit:old")))
        val good = file.readText()
        val bad = listOf("", "nonsense", "12 exact", "abc exact habit:x:1", "12 never habit:y:1", good + "1766")
        file.writeText(bad.joinToString(System.lineSeparator()))

        AlarmBook(context, clock).apply(listOf(notice("habit:new")))

        assertEquals(setOf("habit:new:2"), keys())
    }

    @Test
    public fun `without a file everything is set anew`() {
        AlarmBook(context, clock).apply(listOf(notice("habit:a")))
        file.delete()
        AlarmBook(context, clock).apply(listOf(notice("habit:a")))

        assertEquals(2, CountingAlarms.calls)
        assertTrue(file.exists())
    }
}
