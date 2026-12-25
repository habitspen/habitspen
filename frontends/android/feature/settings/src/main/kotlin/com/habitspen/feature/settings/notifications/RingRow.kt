package com.habitspen.feature.settings.notifications

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.routine.ReminderTarget
import com.habitspen.core.domain.routine.rings
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Habit
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.foldCase
import java.time.LocalTime

/** One line of **What rings**: a Routine with its [sound], or a habit's own reminder without one. */
@Immutable
internal data class RingRow(
    val target: ReminderTarget,
    val time: LocalTime,
    val name: String,
    val color: ColorKey,
    val days: WeekdayMask,
    val sound: RoutineSound?,
)

/** Everything that can remind, by time, a Routine before a habit, then by name (`_WhatRingsCard`). */
internal fun whatRings(habits: List<Habit>, routines: List<Routine>): List<RingRow> {
    val active = habits.filterNot { it.isArchived }
    val used = active.flatMapTo(HashSet()) { it.routineIds }
    val ofRoutines = routines.filter { it.rings && it.id in used }.mapNotNull { it.row() }
    return (ofRoutines + active.mapNotNull { it.row() })
        .sortedWith(compareBy({ it.time }, { it.sound == null }, { it.name.foldCase() }))
}

private fun Routine.row(): RingRow? = time?.let {
    RingRow(
        target = ReminderTarget.OfRoutine(id),
        time = it.start,
        name = name,
        color = color,
        days = ringDays,
        sound = sound,
    )
}

private fun Habit.row(): RingRow? = reminderTime?.let {
    RingRow(
        target = ReminderTarget.OfHabit(id),
        time = it,
        name = name,
        color = color,
        days = currentWeekdays,
        sound = null,
    )
}
