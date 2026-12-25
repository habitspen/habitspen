package com.habitspen.core.reminders

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.habitspen.core.domain.routine.PlannedReminder
import com.habitspen.core.domain.routine.ReminderBody
import com.habitspen.core.domain.routine.ReminderTarget
import com.habitspen.core.domain.routine.RingKind
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineVibration
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.LocalTime

private const val SCHEME = "habitspen"
private const val DATA_PREFIX = "reminder/"
private const val EXTRA_TARGET = "target"
private const val EXTRA_WEEKDAY = "weekday"
private const val EXTRA_SECOND_OF_DAY = "secondOfDay"
private const val EXTRA_TITLE = "title"
private const val EXTRA_BODY = "body"
private const val EXTRA_SOUND = "sound"
private const val EXTRA_VIBRATION = "vibration"

/** One alarm with everything its notification needs, so that it rings without the database. */
internal data class RingNotice(
    /** `habit:<id>` or `routine:<id>`: the words a tap hands on ([ReminderTap]). */
    val target: String,
    val weekday: DayOfWeek,
    val time: LocalTime,
    val title: String,
    val body: String,
    val ring: RingKind,
) {
    /** Names the alarm: one per habit or Routine and weekday. */
    val key: String
        get() = "$target:${weekday.value}"
}

/** The words of [ReminderTap] for this target. */
internal val ReminderTarget.words: String
    get() = when (this) {
        is ReminderTarget.OfHabit -> "habit:${id.value}"
        is ReminderTarget.OfRoutine -> "routine:${id.value}"
    }

internal fun PlannedReminder.toNotice(context: Context): RingNotice = RingNotice(
    target = target.words,
    weekday = weekday,
    time = time,
    title = title,
    body = body.text(context),
    ring = ring,
)

private fun ReminderBody.text(context: Context): String = when (this) {
    ReminderBody.CheckIn -> context.getString(R.string.reminder_check_in)

    ReminderBody.TimeForHabit -> context.getString(R.string.reminder_time_for_habit)

    is ReminderBody.Names -> {
        val names = first.joinToString()
        if (more == 0) names else context.resources.getQuantityString(R.plurals.reminder_names_more, more, names, more)
    }
}

/** Android logs tags and addresses. Keep record IDs in extras and use stable labels for matching. */
internal fun reminderLabel(key: String): String =
    MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).toHexString()

/** The old address is only used to cancel alarms left behind by earlier preview builds. */
internal fun alarmIntent(context: Context, key: String, legacy: Boolean = false): Intent {
    val label = if (legacy) key else reminderLabel(key)
    return Intent(context, AlarmReceiver::class.java).setData(Uri.fromParts(SCHEME, DATA_PREFIX + label, null))
}

internal fun RingNotice.toIntent(context: Context): Intent {
    val intent = alarmIntent(context, key)
        .putExtra(EXTRA_TARGET, target)
        .putExtra(EXTRA_WEEKDAY, weekday.value)
        .putExtra(EXTRA_SECOND_OF_DAY, time.toSecondOfDay())
        .putExtra(EXTRA_TITLE, title)
        .putExtra(EXTRA_BODY, body)
    if (ring is RingKind.Routine) {
        intent.putExtra(EXTRA_SOUND, ring.sound.wire).putExtra(EXTRA_VIBRATION, ring.vibration.wire)
    }
    return intent
}

/** Reads back what [toIntent] wrote, or null when something is missing. */
internal fun ringNoticeOf(intent: Intent): RingNotice? {
    val weekday = DayOfWeek.entries.firstOrNull { it.value == intent.getIntExtra(EXTRA_WEEKDAY, 0) }
    val target = intent.getStringExtra(EXTRA_TARGET)
    val title = intent.getStringExtra(EXTRA_TITLE)
    if (weekday == null || target == null || title == null) return null
    val sound = intent.getStringExtra(EXTRA_SOUND)
    return RingNotice(
        target = target,
        weekday = weekday,
        time = LocalTime.ofSecondOfDay(intent.getIntExtra(EXTRA_SECOND_OF_DAY, 0).toLong()),
        title = title,
        body = intent.getStringExtra(EXTRA_BODY).orEmpty(),
        ring = if (sound == null) {
            RingKind.Habit
        } else {
            RingKind.Routine(
                sound = RoutineSound.fromWire(sound),
                vibration = RoutineVibration.fromWire(intent.getStringExtra(EXTRA_VIBRATION)),
            )
        },
    )
}
