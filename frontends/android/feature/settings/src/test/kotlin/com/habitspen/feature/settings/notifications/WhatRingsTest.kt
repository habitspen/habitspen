package com.habitspen.feature.settings.notifications

import com.habitspen.core.domain.routine.ReminderTarget
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalTime

private val START: LocalDate = LocalDate.of(2026, 3, 2)
private val SEVEN: LocalTime = LocalTime.of(7, 0)

/** Which rows **What rings** has, and in what order (stage-d-reminders.md §6.2). */
class WhatRingsTest {

    private fun habit(
        name: String,
        reminder: LocalTime? = null,
        routine: String? = null,
        isArchived: Boolean = false,
    ): Habit = Habit(
        id = HabitId(name),
        name = name,
        kind = HabitKind.CHECK,
        startDate = START,
        schedule = listOf(ScheduleSegment(START, WeekdayMask.WEEKENDS)),
        routineIds = listOfNotNull(routine?.let(::RoutineId)),
        reminderTime = reminder,
        archivedOn = START.takeIf { isArchived },
    )

    private fun routine(id: String, start: LocalTime? = SEVEN, days: WeekdayMask = WeekdayMask.WEEKDAYS): Routine =
        Routine(id = RoutineId(id), name = id, time = start?.let { RoutineTime(it) }, ringDays = days)

    @Test
    fun `by time, a Routine before a habit, then by name whatever its case`() {
        val habits = listOf(
            habit("b", reminder = SEVEN, routine = "Morning"),
            habit("A", reminder = SEVEN),
            habit("early", reminder = LocalTime.of(5, 0)),
            habit("none"),
        )
        val rows = whatRings(habits, listOf(routine("Morning")))

        assertEquals(listOf("early", "Morning", "A", "b"), rows.map { it.name })
        assertEquals(ReminderTarget.OfRoutine(RoutineId("Morning")), rows[1].target)
        assertEquals(RoutineSound.CHIME, rows[1].sound)
        assertEquals(WeekdayMask.WEEKDAYS, rows[1].days)
        assertEquals(WeekdayMask.WEEKENDS, rows[2].days)
        assertEquals(null, rows[2].sound)
    }

    @Test
    fun `a Routine without a time, a day or an active habit isn't listed`() {
        val habits = listOf(
            habit("one", routine = "any"),
            habit("two", routine = "muted"),
            habit("three", routine = "archived", reminder = SEVEN, isArchived = true),
        )
        val routines = listOf(
            routine("any", start = null),
            routine("muted", days = WeekdayMask.NONE),
            routine("archived"),
            routine("empty"),
        )

        assertEquals(emptyList<RingRow>(), whatRings(habits, routines))
    }
}
