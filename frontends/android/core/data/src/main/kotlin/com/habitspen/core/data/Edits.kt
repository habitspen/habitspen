package com.habitspen.core.data

import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.model.WeekdayMask
import java.time.LocalTime

/** A new value for a field that may also be set to nothing. */
public data class Change<out T>(
    /** What the field becomes. */
    val to: T,
)

/**
 * What the habit editor changed; a `null` field stays as it is stored (`stage-b.md §9.1`). The type
 * of a habit can't change.
 */
public data class HabitEdit(
    /** New name. */
    val name: String? = null,
    /** New description, possibly empty. */
    val description: String? = null,
    /** New score weight. */
    val importance: Importance? = null,
    /** New weekdays, applying from the day of the save. */
    val weekdays: WeekdayMask? = null,
    /** New reminder time, or `Change(null)` to switch the reminder off. */
    val reminderTime: Change<LocalTime?>? = null,
    /** New Tile colour. */
    val color: ColorKey? = null,
    /** New icon. */
    val icon: IconKey? = null,
    /** New set of routines the habit belongs to. */
    val routineIds: List<RoutineId>? = null,
    /** New Group, or `Change(null)` for no Group. */
    val groupId: Change<GroupId?>? = null,
)

/** A new routine, with Flutter's defaults for what isn't given (TL-08). */
public data class NewRoutine(
    /** Routine name. */
    val name: String,
    /** Card colour. */
    val color: ColorKey = ColorKey.GRAY,
    /** Start and optional end, or `null` for a routine at any time. */
    val time: RoutineTime? = null,
    /** Routine icon; automatic follows the start time. */
    val icon: IconKey = IconKey.AUTOMATIC,
    /** Days it rings. */
    val ringDays: WeekdayMask = WeekdayMask.EVERY_DAY,
    /** Reminder sound. */
    val sound: RoutineSound = RoutineSound.CHIME,
    /** Reminder vibration. */
    val vibration: RoutineVibration = RoutineVibration.PULSE,
)

/** What the routine editor changed; a `null` field stays as it is stored. */
public data class RoutineEdit(
    /** New name. */
    val name: String? = null,
    /** New card colour. */
    val color: ColorKey? = null,
    /** New times, or `Change(null)` for no start time. */
    val time: Change<RoutineTime?>? = null,
    /** New icon. */
    val icon: IconKey? = null,
    /** New ring days. */
    val ringDays: WeekdayMask? = null,
    /** New reminder sound. */
    val sound: RoutineSound? = null,
    /** New reminder vibration. */
    val vibration: RoutineVibration? = null,
)
