package com.habitspen.feature.tiles.routine

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.limits.MAX_ROUTINE_NAME
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Habit
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.codePointLength
import com.habitspen.core.model.minuteOfDay
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.serialization.Serializable
import java.time.LocalTime

private const val MINUTES_PER_HOUR = 60
private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR

/** 7:00 PM, where a new Routine starts. */
private const val NEW_START_MINUTE = 19 * MINUTES_PER_HOUR

/** Noon, shown when a time is switched on for a Routine that had none. */
private const val NOON_MINUTE = 12 * MINUTES_PER_HOUR

/** What the Routine editor's fields hold, kept in saved state. */
@Immutable
@Serializable
internal data class RoutineDraft(
    val name: String = "",
    /** A routine icon key, or `""` to follow the start time. */
    val icon: String = IconKey.AUTOMATIC.wire,
    val color: ColorKey = ColorKey.YELLOW,
    val hasTime: Boolean = true,
    val startMinute: Int = NEW_START_MINUTE,
    val hasEnd: Boolean = false,
    val endMinute: Int = NEW_START_MINUTE + MINUTES_PER_HOUR,
    val weekdays: Int = WeekdayMask.EVERY_DAY.bits,
    val sound: RoutineSound = RoutineSound.CHIME,
    val vibration: RoutineVibration = RoutineVibration.PULSE,
    val habitIds: List<String> = emptyList(),
) {
    val days: WeekdayMask
        get() = WeekdayMask(weekdays)

    /** Start and end as they will be saved; null without a start time. */
    val time: RoutineTime?
        get() = if (hasTime) {
            RoutineTime(start = timeOf(startMinute), end = if (hasEnd) timeOf(endMinute) else null)
        } else {
            null
        }

    /** True while it has a time and a day to ring on. */
    val ringing: Boolean
        get() = hasTime && days != WeekdayMask.NONE

    /** Turns the start time on or off; without one there is no end time either. */
    fun withTime(on: Boolean): RoutineDraft = copy(hasTime = on, hasEnd = on && hasEnd)

    /** Turns the end time on, an hour after the start when it would equal it. */
    fun withEnd(on: Boolean): RoutineDraft {
        val collides = on && endMinute == startMinute
        val end = if (collides) (startMinute + MINUTES_PER_HOUR) % MINUTES_PER_DAY else endMinute
        return copy(hasEnd = on, endMinute = end)
    }

    /** Forgets members that no longer exist. */
    fun without(habits: List<Habit>): RoutineDraft {
        val live = habits.mapTo(HashSet()) { it.id.value }
        return copy(habitIds = habitIds.filter { it in live })
    }

    /** True when saving this form would change nothing about [original] (`_dirty`). */
    fun matches(original: RoutineDraft): Boolean = name.trimWhiteSpace() == original.name.trimWhiteSpace() &&
        icon == original.icon &&
        color == original.color &&
        hasTime == original.hasTime &&
        (!hasTime || matchesRinging(original)) &&
        habitIds.toSet() == original.habitIds.toSet()

    private fun matchesRinging(original: RoutineDraft): Boolean = startMinute == original.startMinute &&
        hasEnd == original.hasEnd &&
        (!hasEnd || endMinute == original.endMinute) &&
        weekdays == original.weekdays &&
        sound == original.sound &&
        vibration == original.vibration

    fun isValid(): Boolean = name.trimWhiteSpace().let { it.isNotEmpty() && it.codePointLength() <= MAX_ROUTINE_NAME }
}

private fun timeOf(minute: Int): LocalTime = LocalTime.of(minute / MINUTES_PER_HOUR, minute % MINUTES_PER_HOUR)

/** The form as it opens for an existing Routine with its [members]. */
internal fun Routine.toDraft(members: List<Habit>): RoutineDraft {
    val start = time?.start?.minuteOfDay ?: NOON_MINUTE
    val end = time?.end?.minuteOfDay
    return RoutineDraft(
        name = name,
        icon = if (icon.isRoutineIcon) icon.wire else IconKey.AUTOMATIC.wire,
        color = ColorKey.fromWire(color.palette.wire, fallback = ColorKey.GRAY),
        hasTime = time != null,
        startMinute = start,
        hasEnd = end != null,
        endMinute = end ?: ((start + MINUTES_PER_HOUR) % MINUTES_PER_DAY),
        weekdays = ringDays.bits,
        sound = sound,
        vibration = vibration,
        habitIds = members.map { it.id.value },
    )
}
