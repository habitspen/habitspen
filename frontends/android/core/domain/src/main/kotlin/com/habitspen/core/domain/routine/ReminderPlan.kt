package com.habitspen.core.domain.routine

import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineVibration
import java.time.DayOfWeek
import java.time.LocalTime

/** Most reminders set at once: Android refuses an app's 501st alarm (stage-d-reminders.md §2). */
public const val MAX_REMINDERS: Int = 450

private const val MOST_NAMES = 4
private const val NAMES_BEFORE_MORE = 3

/** What a reminder is about, and what a tap on it opens. */
public sealed interface ReminderTarget {
    /** The reminder of a Routine. */
    public data class OfRoutine(
        /** The Routine that rings. */
        val id: RoutineId,
    ) : ReminderTarget

    /** A habit's own reminder. */
    public data class OfHabit(
        /** The habit that rings. */
        val id: HabitId,
    ) : ReminderTarget
}

/** What the second line of a reminder says. */
public sealed interface ReminderBody {
    /** The habits of a Routine that are due that day. */
    public data class Names(
        /** The names shown, in stored order. */
        val first: List<String>,
        /** How many habits are left out behind them. */
        val more: Int,
    ) : ReminderBody

    /** For a habit to tick or fill. */
    public data object TimeForHabit : ReminderBody

    /** For an Avoid habit. */
    public data object CheckIn : ReminderBody
}

/** How a reminder sounds and vibrates. */
public sealed interface RingKind {
    /** With the phone's own sound and vibration. */
    public data object Habit : RingKind

    /** As chosen in the Routine's editor. */
    public data class Routine(
        /** The sound to play. */
        val sound: RoutineSound,
        /** The pattern to vibrate. */
        val vibration: RoutineVibration,
    ) : RingKind
}

/** One reminder on one weekday, every week. */
public data class PlannedReminder(
    /** What it is about. */
    val target: ReminderTarget,
    /** The day it rings on. */
    val weekday: DayOfWeek,
    /** The time it rings at. */
    val time: LocalTime,
    /** The name of the habit or Routine. */
    val title: String,
    /** What the second line says. */
    val body: ReminderBody,
    /** How it sounds and vibrates. */
    val ring: RingKind,
)

/** Everything that should ring. */
public data class ReminderPlan(
    /** The reminders to set, at most [MAX_REMINDERS]. */
    val reminders: List<PlannedReminder>,
    /** How many more there would be. */
    val skipped: Int,
)

/** A Routine with a start time and at least one ring day, whether or not a habit is in it. */
public val Routine.rings: Boolean
    get() = time != null && ringDays.bits != 0

/**
 * Works out what should ring on which weekday (R-01, R-02, stage-d-reminders.md §2). It doesn't
 * depend on today: a habit that is already done rings too, as in Flutter's `planReminders`.
 */
public fun planReminders(habits: List<Habit>, routines: List<Routine>): ReminderPlan {
    val live = habits.filterNot { it.isArchived }
    val all = routines.flatMap { it.reminders(live) } + live.flatMap { it.reminders() }
    if (all.size <= MAX_REMINDERS) return ReminderPlan(reminders = all, skipped = 0)
    return ReminderPlan(
        reminders = all.sortedWith(FIRST_TO_KEEP).take(MAX_REMINDERS),
        skipped = all.size - MAX_REMINDERS,
    )
}

private val FIRST_TO_KEEP: Comparator<PlannedReminder> = compareBy(
    { it.target is ReminderTarget.OfHabit },
    { it.time },
    { it.weekday },
    { it.target.idText },
)

private val ReminderTarget.idText: String
    get() = when (this) {
        is ReminderTarget.OfHabit -> id.value
        is ReminderTarget.OfRoutine -> id.value
    }

private fun Routine.reminders(habits: List<Habit>): List<PlannedReminder> {
    val start = time?.start ?: return emptyList()
    val members = habits.filter { id in it.routineIds }
    return ringDays.days.mapNotNull { day ->
        val due = members.filter { day in it.currentWeekdays }
        if (due.isEmpty()) return@mapNotNull null
        PlannedReminder(
            target = ReminderTarget.OfRoutine(id),
            weekday = day,
            time = start,
            title = name,
            body = namesOf(due),
            ring = RingKind.Routine(sound = sound, vibration = vibration),
        )
    }
}

private fun namesOf(habits: List<Habit>): ReminderBody.Names {
    val shown = if (habits.size > MOST_NAMES) NAMES_BEFORE_MORE else habits.size
    return ReminderBody.Names(first = habits.take(shown).map { it.name }, more = habits.size - shown)
}

private fun Habit.reminders(): List<PlannedReminder> {
    val at = reminderTime ?: return emptyList()
    return currentWeekdays.days.map { day ->
        PlannedReminder(
            target = ReminderTarget.OfHabit(id),
            weekday = day,
            time = at,
            title = name,
            body = if (kind == HabitKind.AVOID) ReminderBody.CheckIn else ReminderBody.TimeForHabit,
            ring = RingKind.Habit,
        )
    }
}
