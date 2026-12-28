package com.habitspen.feature.today

import com.habitspen.core.domain.routine.RoutineStop
import com.habitspen.core.domain.routine.StopMark
import com.habitspen.core.domain.routine.currentRoutineIndex
import com.habitspen.core.domain.routine.inDayOrder
import com.habitspen.core.domain.routine.resolveRoutineIcon
import com.habitspen.core.domain.routine.routineTimeline
import com.habitspen.core.domain.scoring.DayItem
import com.habitspen.core.domain.scoring.DayView
import com.habitspen.core.domain.scoring.isComplete
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.Routine
import com.habitspen.core.model.minuteOfDay

/**
 * The Routine cards of [view]'s day (`buildTodayRoutines`), every Routine in the order of the day.
 * [minute] is the time on today, and null on any other day.
 */
internal fun routineCards(view: DayView, routines: List<Routine>, minute: Int?, isFuture: Boolean): TodayRoutines {
    val stops = routineTimeline(items = view.items, routines = routines, minute = minute)
        .mapNotNull { stop -> stop.routine?.let { it.id to stop } }
        .toMap()
    val ordered = inDayOrder(routines)
    // One row a habit, however many Routines it is in.
    val rows = HashMap<HabitId, RoutineRow>()
    val cards = ordered.map { routine ->
        val stop = stops[routine.id]?.takeIf { it.total > 0 }
        RoutineCard(
            id = routine.id,
            name = routine.name,
            icon = resolveRoutineIcon(routine),
            color = routine.color,
            time = routine.time,
            status = if (stop == null) RoutineStatus.NoHabits else status(stop, routine, minute, isFuture),
            featured = stop != null && !isFuture && !stop.complete && stop.featured,
            finished = stop?.finished ?: 0,
            rows = stop?.items.orEmpty().map { item -> rows.getOrPut(item.habit.id) { rowOf(item) } },
        )
    }
    val due = cards.filter { it.total > 0 }.mapTo(HashSet()) { it.id }
    return TodayRoutines(
        cards = cards,
        current = if (minute == null || cards.isEmpty()) {
            null
        } else {
            currentRoutineIndex(routines = ordered, minute = minute, due = due)
                ?: cards.indexOfFirst { it.featured }.coerceAtLeast(0)
        },
    )
}

private fun rowOf(item: DayItem): RoutineRow = RoutineRow(
    id = item.habit.id,
    name = item.habit.name,
    kind = item.habit.kind,
    icon = item.habit.icon,
    color = item.habit.color,
    done = isComplete(item.value),
)

private fun status(stop: RoutineStop, routine: Routine, minute: Int?, isFuture: Boolean): RoutineStatus {
    val start = routine.time?.start?.minuteOfDay
    return when {
        isFuture -> RoutineStatus.Later

        stop.complete -> RoutineStatus.Done

        stop.featured && stop.mark != StopMark.NOW && minute != null && start != null && start > minute ->
            RoutineStatus.StartsIn(start - minute)

        stop.featured || stop.passed -> RoutineStatus.Left(stop.left)

        else -> RoutineStatus.Later
    }
}
