package com.habitspen.core.domain.routine

import com.habitspen.core.domain.scoring.DayItem
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test

/**
 * Verifies multi-routine membership, deleted/unknown routine IDs, and the Other stop (SH-18, 03b §3, §5).
 */
public class MembershipTest {

    private val day: LocalDate = LocalDate.of(2026, 12, 22)
    private val morning: Routine = Routine(
        id = RoutineId("morning"),
        name = "Morning",
        position = 0,
        time = RoutineTime(LocalTime.of(6, 0)),
    )
    private val evening: Routine = Routine(
        id = RoutineId("evening"),
        name = "Evening",
        position = 1,
        time = RoutineTime(LocalTime.of(19, 0)),
    )
    private val unused: Routine = Routine(
        id = RoutineId("unused"),
        name = "Unused",
        position = 2,
        time = RoutineTime(LocalTime.of(12, 0)),
    )

    private fun habit(id: String, routineIds: List<RoutineId>, kind: HabitKind = HabitKind.CHECK): Habit = Habit(
        id = HabitId(id),
        name = id,
        kind = kind,
        startDate = day,
        schedule = listOf(ScheduleSegment(day, WeekdayMask.EVERY_DAY)),
        routineIds = routineIds,
    )

    @Test
    public fun `a habit in two routines appears and counts in both stops`() {
        val shared = habit("water", listOf(morning.id, evening.id))
        val eveningOnly = habit("journal", listOf(evening.id))

        val unloggedStops = routineTimeline(
            items = listOf(
                DayItem(shared, value = null, hasNote = false),
                DayItem(eveningOnly, value = null, hasNote = false),
            ),
            routines = listOf(morning, evening, unused),
            minute = 7 * 60,
        )
        assertEquals(listOf(morning.id, evening.id), unloggedStops.map { it.routine?.id })
        assertEquals(1, unloggedStops[0].total)
        assertEquals(0, unloggedStops[0].finished)
        assertEquals(2, unloggedStops[1].total)
        assertEquals(0, unloggedStops[1].finished)

        val loggedStops = routineTimeline(
            items = listOf(
                DayItem(shared, value = 100, hasNote = false),
                DayItem(eveningOnly, value = null, hasNote = false),
            ),
            routines = listOf(morning, evening, unused),
            minute = 7 * 60,
        )
        assertEquals(1, loggedStops[0].finished)
        assertEquals(true, loggedStops[0].complete)
        assertEquals(1, loggedStops[1].finished)
        assertEquals(1, loggedStops[1].left)
        assertEquals(StopMark.NEXT, loggedStops[1].mark)
        assertEquals(true, loggedStops[1].featured)
    }

    @Test
    public fun `unknown routine IDs are ignored when a live routine matches and route to Other when none match`() {
        val mixed = habit("mixed", listOf(RoutineId("deleted-1"), morning.id, RoutineId("deleted-2")))
        val onlyUnknown = habit("orphan", listOf(RoutineId("deleted-1"), RoutineId("deleted-2")))
        val noRoutine = habit("loose", emptyList())

        val stops = routineTimeline(
            items = listOf(
                DayItem(mixed, value = 100, hasNote = false),
                DayItem(onlyUnknown, value = null, hasNote = false),
                DayItem(noRoutine, value = 100, hasNote = false),
            ),
            routines = listOf(morning, evening),
            minute = 7 * 60,
        )

        assertEquals(2, stops.size)
        assertEquals(morning.id, stops[0].routine?.id)
        assertEquals(listOf(mixed.id), stops[0].items.map { it.habit.id })

        assertNull(stops[1].routine)
        assertEquals(listOf(onlyUnknown.id, noRoutine.id), stops[1].items.map { it.habit.id })
        assertEquals(2, stops[1].total)
        assertEquals(1, stops[1].finished)
    }
}
