package com.habitspen.core.reminders

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Looper
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.NewRoutine
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** A Tuesday. */
internal val TODAY: LocalDate = LocalDate.of(2026, 12, 22)

/** How many alarms Android lets one app have. */
private const val ANDROIDS_LIMIT = 500

/** Hands out [reminders] to the receivers, as the app does. */
public class ReminderTestApp :
    Application(),
    ReminderDependencies {
    internal var current: Reminders? = null

    override val reminders: Reminders
        get() = checkNotNull(current)
}

/** Android's alarms, counting what is asked of them, refusing on request and from the 501st on. */
@Implements(AlarmManager::class)
public class CountingAlarms : ShadowAlarmManager() {

    @Implementation
    public override fun setExactAndAllowWhileIdle(type: Int, triggerAtMs: Long, operation: PendingIntent) {
        calls++
        if (refusesExact) throw SecurityException("no exact alarms")
        refuseOverLimit()
        note(keyOf(operation), isExact = true)
        super.setExactAndAllowWhileIdle(type, triggerAtMs, operation)
    }

    @Implementation
    public override fun setAndAllowWhileIdle(type: Int, triggerAtMs: Long, operation: PendingIntent) {
        calls++
        check(!refusesAll) { "Maximum limit of concurrent alarms 500 reached" }
        refuseOverLimit()
        note(keyOf(operation), isExact = false)
        super.setAndAllowWhileIdle(type, triggerAtMs, operation)
    }

    private fun refuseOverLimit() {
        check(scheduledAlarms.size < ANDROIDS_LIMIT) { "Maximum limit of concurrent alarms 500 reached" }
    }

    /** What the tests ask and set. */
    public companion object {
        internal var calls: Int = 0
        internal var refusesExact: Boolean = false
        internal var refusesAll: Boolean = false
        private val exactKeys = mutableSetOf<String>()
        internal val exact: Set<String> get() = exactKeys

        internal fun note(key: String, isExact: Boolean) {
            if (isExact) exactKeys += key else exactKeys -= key
        }

        internal fun startAnew() {
            calls = 0
            refusesExact = false
            refusesAll = false
            exactKeys.clear()
        }
    }
}

internal fun keyOf(operation: PendingIntent): String =
    checkNotNull(shadowOf(operation).savedIntent.data).schemeSpecificPart.removePrefix("reminder/")

/** A store, a clock and a phone for the tests of [Reminders]. Everything runs on [test]'s virtual time. */
internal class ReminderWorld(private val test: TestScope) : AutoCloseable {
    val app: ReminderTestApp = RuntimeEnvironment.getApplication() as ReminderTestApp
    val clock = MutableClock(date = TODAY, time = LocalTime.NOON)
    private val io = StandardTestDispatcher(test.testScheduler)
    private val temp = TempHabitStore.create(clock = clock, dispatcher = io)
    private val process = test.backgroundScope + SupervisorJob(test.backgroundScope.coroutineContext[Job]) + io
    val store: HabitStore = temp.store
    val notifications: NotificationManager = app.getSystemService(NotificationManager::class.java)
    val alarms: AlarmManager = app.getSystemService(AlarmManager::class.java)
    val file = File(app.noBackupFilesDir, "reminders.txt")

    val reminders: Reminders
        get() = app.reminders

    init {
        CountingAlarms.startAnew()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        newProcess()
    }

    /** The app was closed and opened: nothing in memory is left. The old one hears nothing more. */
    fun newProcess() {
        process.coroutineContext.cancelChildren()
        app.current = Reminders(context = app, store = store, clock = clock, scope = process, io = io)
    }

    /** Opens the store as a guest and starts the reminders. */
    suspend fun start() {
        store.open()
        store.state.first { it is StoreState.Ready }
        store.startGuest()
        reminders.start()
        settle()
    }

    fun settle() {
        test.runCurrent()
    }

    suspend fun addHabit(
        name: String,
        reminder: LocalTime? = null,
        days: WeekdayMask = WeekdayMask.of(TODAY.dayOfWeek),
    ): HabitId {
        val new = NewHabit(
            name = name,
            kind = HabitKind.CHECK,
            weekdays = days,
            startDate = TODAY,
            reminderTime = reminder,
        )
        val saved = store.habits.add(new) as WriteResult.Saved
        settle()
        return saved.value.id
    }

    suspend fun addRoutine(name: String, start: LocalTime, sound: RoutineSound, habits: Set<HabitId>): RoutineId {
        val new = NewRoutine(name = name, time = RoutineTime(start), sound = sound)
        val saved = store.routines.add(new, habits) as WriteResult.Saved
        settle()
        return saved.value.id
    }

    /** Lets the alarm called [key] come, as Android does it. */
    fun ring(key: String) {
        val alarm = shadowOf(alarms).scheduledAlarms.first { keyOf(it.sends) == key }
        alarm.sends.send()
        shadowOf(Looper.getMainLooper()).idle()
        settle()
    }

    /** Sends the app one of Android's broadcasts. */
    fun send(action: String) {
        app.sendBroadcast(Intent(action).setPackage(app.packageName))
        shadowOf(Looper.getMainLooper()).idle()
        settle()
    }

    /** What stands in the notification shade: title and text. */
    fun shown(): List<Pair<String, String>> = notifications.activeNotifications.map {
        val words = it.notification.extras
        words.getString(Notification.EXTRA_TITLE).orEmpty() to words.getString(Notification.EXTRA_TEXT).orEmpty()
    }

    /** The keys of the alarms that are set, with their moments in the clock's zone. */
    fun set(): Map<String, String> = shadowOf(alarms).scheduledAlarms.associate {
        val moment = Instant.ofEpochMilli(it.triggerAtMs).atZone(clock.zone).toLocalDateTime()
        keyOf(it.sends) to moment.toString()
    }

    override fun close() {
        temp.close()
    }
}

/** What this alarm sends when it comes. */
// Reason: Robolectric offers it in no other place.
@Suppress("DEPRECATION")
internal val ShadowAlarmManager.ScheduledAlarm.sends: PendingIntent
    get() = checkNotNull(operation)
