package com.habitspen.core.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

private const val TAG = "HabitsPen"
private const val FILE_NAME = "reminders.txt"
private const val EXACT = "exact"
private const val INEXACT = "inexact"
private const val PARTS = 3

/** Without the permission for exact times Android may bring an alarm up to an hour late. */
private val STILL_ON_ITS_WAY: Duration = Duration.ofHours(2)

private data class Booked(val moment: Instant, val isExact: Boolean)

/**
 * The app's alarms, and which of them are set, as Android can't be asked (R-05,
 * stage-d-reminders.md §3.4). Every call belongs on the one worker of [Reminders].
 */
internal class AlarmBook(private val context: Context, private val clock: Clock) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val booked: MutableMap<String, Booked> by lazy { read() }
    private var written: String? = null

    /** What this process has set itself. Android forgets alarms without a word, so only this counts as set. */
    private val setHere = HashMap<String, RingNotice>()
    private var isPlanned = false
    private var plannedZone: ZoneId? = null
    private var plannedExact = false
    private var hasFailed = false

    /** True when the zone or the permission for exact times changed since the last plan, or an alarm failed. */
    fun isOutdated(): Boolean = isPlanned && (hasFailed || plannedZone != clock.zone || plannedExact != allowsExact())

    /** Android may have dropped every alarm: the next [apply] sets all of them. */
    fun forget(afterUpdate: Boolean) {
        // A preview before Stage D's check put the record ID itself in the address.
        if (afterUpdate) {
            booked.keys.forEach { key ->
                find(key, legacy = true)?.let { old ->
                    alarms.cancel(old)
                    old.cancel()
                }
            }
        }
        setHere.clear()
    }

    /** Makes the alarms match [notices], touching only what differs. */
    fun apply(notices: List<RingNotice>) {
        val now = clock.instant()
        val zone = clock.zone
        val exact = allowsExact()
        hasFailed = false
        // First of all, as Android refuses the 501st alarm: a full set may take the place of another.
        val wanted = notices.mapTo(HashSet()) { it.key }
        booked.keys.filter { it !in wanted }.forEach(::cancel)
        for (notice in notices) {
            val old = booked[notice.key]
            val moment = nextRing(notice.weekday, notice.time, zone, after = now)
            when {
                setHere[notice.key] == notice && old == Booked(moment, exact) -> Unit
                old != null && isOnItsWay(notice, old, zone, now) -> renew(notice)
                else -> set(notice, moment, exact)
            }
        }
        isPlanned = true
        plannedZone = zone
        plannedExact = exact
        write()
        if (hasFailed) Log.w(TAG, "Android refused to set a reminder")
    }

    /** An edit can land after Android sent the broadcast but before our worker handles it. */
    fun currentNotice(sent: RingNotice): RingNotice? {
        if (!isPlanned) return sent
        // A moved alarm already has its replacement. Leave that booking alone.
        return setHere[sent.key]?.takeIf { it.time == sent.time }
    }

    /** Sets [notice], which has just rung, for the week after. */
    fun setForNextWeek(notice: RingNotice) {
        // An alarm that comes a moment early must not be set for the same day again.
        val rung = booked[notice.key]?.moment ?: Instant.MIN
        val moment = nextRing(notice.weekday, notice.time, clock.zone, after = maxOf(a = clock.instant(), b = rung))
        set(notice, moment, allowsExact())
        write()
    }

    /** Takes every alarm away, and the file with them. */
    fun clear() {
        booked.keys.toList().forEach(::cancel)
        isPlanned = true
        plannedZone = clock.zone
        plannedExact = allowsExact()
        hasFailed = false
        written = null
        file().delete()
    }

    fun allowsExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    /** The alarm's time is over but it hasn't come yet: setting it anew would swallow it. */
    private fun isOnItsWay(notice: RingNotice, old: Booked, zone: ZoneId, now: Instant): Boolean = old.moment <= now &&
        old.moment > now - STILL_ON_ITS_WAY &&
        nextRing(notice.weekday, notice.time, zone, after = old.moment.minusMillis(1)) == old.moment &&
        // After a restart or a forced stop it will never come.
        find(notice.key) != null

    private fun renew(notice: RingNotice) {
        broadcast(notice)
        setHere[notice.key] = notice
    }

    private fun set(notice: RingNotice, moment: Instant, exact: Boolean) {
        val set = if (exact && schedule(notice, moment, exact = true)) {
            Booked(moment, isExact = true)
        } else if (schedule(notice, moment, exact = false)) {
            Booked(moment, isExact = false)
        } else {
            null
        }
        if (set == null) {
            hasFailed = true
            cancel(notice.key)
        } else {
            booked[notice.key] = set
            setHere[notice.key] = notice
        }
    }

    private fun schedule(notice: RingNotice, moment: Instant, exact: Boolean): Boolean {
        val intent = broadcast(notice)
        return try {
            if (exact) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, moment.toEpochMilli(), intent)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, moment.toEpochMilli(), intent)
            }
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            // Android's limit of 500 alarms.
            false
        }
    }

    private fun broadcast(notice: RingNotice): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        notice.toIntent(context),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun find(key: String, legacy: Boolean = false): PendingIntent? = PendingIntent.getBroadcast(
        context,
        0,
        alarmIntent(context, key, legacy),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
    )

    private fun cancel(key: String) {
        find(key)?.let {
            alarms.cancel(it)
            it.cancel()
        }
        booked.remove(key)
        setHere.remove(key)
    }

    private fun file(): File = File(context.noBackupFilesDir, FILE_NAME)

    private fun read(): MutableMap<String, Booked> {
        val text = try {
            file().readText()
        } catch (_: IOException) {
            return HashMap()
        }
        return text.lineSequence().mapNotNull(::readLine).toMap(HashMap())
    }

    /** `<moment in ms> exact|inexact <key>`; anything else is skipped, and its alarm is set anew. */
    private fun readLine(line: String): Pair<String, Booked>? {
        val parts = line.split(' ', limit = PARTS)
        val moment = parts.first().toLongOrNull()
        if (parts.size < PARTS || moment == null || (parts[1] != EXACT && parts[1] != INEXACT)) return null
        return Uri.decode(parts[2]) to Booked(Instant.ofEpochMilli(moment), isExact = parts[1] == EXACT)
    }

    private fun write() {
        val text = booked.entries.joinToString(separator = "") { (key, alarm) ->
            "${alarm.moment.toEpochMilli()} ${if (alarm.isExact) EXACT else INEXACT} ${Uri.encode(key, ":")}\n"
        }
        if (text == written) return
        val target = file()
        val fresh = File(target.path + ".new")
        try {
            fresh.writeText(text)
            Files.move(fresh.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            written = text
        } catch (_: IOException) {
            Log.w(TAG, "The list of reminders could not be written")
        }
    }
}
