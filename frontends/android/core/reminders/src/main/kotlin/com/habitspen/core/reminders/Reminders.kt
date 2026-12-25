package com.habitspen.core.reminders

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Mode
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.domain.routine.planReminders
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.util.concurrent.atomic.AtomicBoolean

/** Android gives a receiver ten seconds. */
private const val PATIENCE_MS = 8_000L

/** What the phone allows reminders to do. */
public data class ReminderStatus(
    /** Whether Android shows the app's notifications. */
    val isAllowed: Boolean,
    /** Whether they come at the exact minute; else up to an hour late. */
    val isOnTime: Boolean,
)

/** What Android's receivers need. The app's `Application` hands it out (02 §5.5). */
public interface ReminderDependencies {
    /** The reminders of this process. */
    public val reminders: Reminders
}

/** The words a tap on a reminder starts the app with (stage-d.md §3.1). */
public object ReminderTap {
    /** Name of the text extra; its value is `habit:<id>` or `routine:<id>`. */
    public const val EXTRA: String = "com.habitspen.app.extra.REMINDER"
}

/**
 * Keeps Android's alarms as the habits and Routines want them (R-01 to R-05,
 * stage-d-reminders.md §3).
 *
 * Everything that touches alarms, channels or the alarm file runs on one worker, in blocks that
 * can't suspend, so two of them never mix.
 */
public class Reminders(
    context: Context,
    private val store: HabitStore,
    clock: Clock,
    private val scope: CoroutineScope,
    io: CoroutineDispatcher,
) {
    private val context: Context = context.applicationContext ?: context
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val worker = io.limitedParallelism(1)
    private val book = AlarmBook(this.context, clock)
    private val channels = RingChannels(this.context)
    private val isStarted = AtomicBoolean(false)
    private val hasAsked = AtomicBoolean(false)

    /** True after the person said no to notifications in this process. */
    @Volatile
    public var wasDenied: Boolean = false
        private set

    /** Follows the store from now on. A second call does nothing. */
    public fun start() {
        if (!isStarted.compareAndSet(false, true)) return
        scope.launch {
            store.state
                .filterIsInstance<StoreState.Ready>()
                .distinctUntilChanged { old, new -> old.snapshot.ringsLike(new.snapshot) }
                .collect { withContext(worker) { applyLatest() } }
        }
    }

    /** On every return to the app: sets the alarms anew if the zone, a permission or a failure asks for it. */
    public fun refresh() {
        if (!isStarted.get()) return
        scope.launch {
            withContext(worker) { if (book.isOutdated()) applyLatest() }
        }
    }

    /** What the phone allows right now. */
    public suspend fun status(): ReminderStatus = withContext(worker) {
        ReminderStatus(
            isAllowed = notifications.areNotificationsEnabled(),
            isOnTime = book.allowsExact(),
        )
    }

    /** Whether to ask for the permission to show notifications now. True at most once per process. */
    public fun shouldAsk(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !notifications.areNotificationsEnabled() &&
        hasAsked.compareAndSet(false, true)

    /** The person answered Android's question about notifications. */
    public fun answered(allowed: Boolean) {
        hasAsked.set(true)
        wasDenied = !allowed
    }

    /** An alarm came: shows [notice] and sets it for next week, then calls [done]. */
    internal fun ring(notice: RingNotice, done: () -> Unit) {
        scope.launch {
            try {
                withContext(worker) {
                    book.currentNotice(notice)?.let { current ->
                        show(current)
                        book.setForNextWeek(current)
                    }
                }
            } finally {
                done()
            }
        }
    }

    /**
     * The phone started, the app was updated, or the clock, the zone or the permission for exact
     * times changed. [done] is called in time even if the store isn't open by then.
     */
    internal fun setAnew(afterUpdate: Boolean, done: () -> Unit) {
        val work = scope.launch {
            store.state.first { it !is StoreState.Opening }
            withContext(worker) {
                book.forget(afterUpdate)
                applyLatest()
            }
        }
        scope.launch {
            withTimeoutOrNull(PATIENCE_MS) { work.join() }
            done()
        }
    }

    /** Only on [worker]. It reads the store itself, so whichever call is last leaves the newest state. */
    private fun applyLatest() {
        val snapshot = (store.state.value as? StoreState.Ready)?.snapshot ?: return
        if (snapshot.meta.mode == Mode.SIGNED_OUT) {
            book.clear()
            notifications.cancelAll()
            return
        }
        val plan = planReminders(habits = snapshot.habits, routines = snapshot.routines)
        val rings = plan.reminders.mapTo(HashSet()) { it.ring }
        rings.forEach(channels::ensure)
        book.apply(plan.reminders.map { it.toNotice(context) })
        channels.prune(rings)
    }

    private fun show(notice: RingNotice) {
        channels.ensure(notice.ring)
        val tag = reminderLabel(notice.target)
        val notification = Notification.Builder(context, channels.idOf(notice.ring))
            .setSmallIcon(R.drawable.ic_stat_habit)
            .setContentTitle(notice.title)
            .setContentText(notice.body)
            .setContentIntent(opening(notice.target, tag))
            .setAutoCancel(true)
            .build()
        notifications.notify(tag, notice.weekday.value, notification)
    }

    /** Opens the app with the words of [ReminderTap]. The address keeps two reminders' taps apart. */
    private fun opening(target: String, tag: String): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        launch.setData(Uri.fromParts("habitspen", tag, null))
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(ReminderTap.EXTRA, target)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getActivity(context, 0, launch, flags)
    }
}

/** True when nothing that rings differs. An unchanged list stays the same object, so a tick costs nothing. */
private fun Snapshot.ringsLike(other: Snapshot): Boolean =
    habits === other.habits && routines === other.routines && meta.mode == other.meta.mode
