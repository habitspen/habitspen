package com.habitspen.feature.tiles.tab

import com.habitspen.core.data.Snapshot
import com.habitspen.core.domain.groups.ReorderLine
import com.habitspen.core.domain.groups.habitParts
import com.habitspen.core.domain.groups.liveGroupId
import com.habitspen.core.domain.groups.reorderLines
import com.habitspen.core.domain.routine.RoutineStop
import com.habitspen.core.domain.routine.StopMark
import com.habitspen.core.domain.routine.inDayOrder
import com.habitspen.core.domain.routine.isFinished
import com.habitspen.core.domain.routine.resolveRoutineIcon
import com.habitspen.core.domain.routine.routineTimeline
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.Routine
import com.habitspen.core.model.minuteOfDay
import java.time.LocalDate

/** What the Tiles tab shows of [snapshot] on [today] at [minute] after midnight. */
internal fun tilesContent(snapshot: Snapshot, today: LocalDate, minute: Int): TilesUiState {
    val (archived, active) = snapshot.habits.partition { it.isArchived }
    val routines = inDayOrder(snapshot.routines)
    val day = snapshot.dayView(today)
    val done = routineTimeline(items = day.items, routines = routines, minute = null)
        .filter { it.total > 0 && it.complete }
        .mapNotNullTo(HashSet()) { it.routine?.id }
    return TilesUiState(
        ready = true,
        activeCount = active.size,
        groupCount = snapshot.groups.size,
        parts = groupParts(snapshot, active, routines),
        reorder = reorderRows(snapshot, active),
        archived = archived.map { it.look() },
        routines = routines.map { routine ->
            RoutineRowState(
                id = routine.id,
                name = routine.name,
                icon = resolveRoutineIcon(routine),
                color = routine.color,
                time = routine.time,
                days = routine.ringDays,
                habitCount = active.count { routine.id in it.routineIds },
                doneToday = routine.id in done,
            )
        },
        timeline = timeline(routineTimeline(day.items, routines, minute), routines, minute),
    )
}

private fun Habit.look(): HabitLook = HabitLook(id = id, name = name, kind = kind, color = color, icon = icon)

private fun groupParts(snapshot: Snapshot, active: List<Habit>, routines: List<Routine>): List<GroupPart> {
    val folded = snapshot.meta.tilesFoldedGroups
    return habitParts(items = active, groups = snapshot.groups, keepEmptyGroups = true) { it.groupId }
        .map { part ->
            GroupPart(
                group = part.group,
                folded = part.group?.id in folded,
                rows = part.items.map { habit ->
                    HabitRowState(
                        look = habit.look(),
                        days = habit.currentWeekdays,
                        routineNames = routines.filter { it.id in habit.routineIds }.map { it.name },
                        reminder = habit.reminderTime,
                        importance = habit.importance,
                    )
                },
            )
        }
}

private fun reorderRows(snapshot: Snapshot, active: List<Habit>): List<ReorderRow> {
    val groups = snapshot.groups
    val live = groups.mapTo(HashSet()) { it.id }
    val lines = reorderLines(habits = active, groups = groups)
    return lines.mapIndexed { position, line ->
        when (line) {
            is ReorderLine.Heading -> {
                val at = groups.indexOfFirst { it.id == line.group.id }
                ReorderRow.Heading(group = line.group, canUp = at > 0, canDown = at < groups.lastIndex)
            }

            is ReorderLine.HabitLine -> ReorderRow.Item(
                look = line.habit.look(),
                groupId = liveGroupId(line.habit, live),
                canUp = position > 0,
                canDown = position < lines.lastIndex,
            )
        }
    }
}

/** A card per Routine with something due today, in day order. */
private fun timeline(stops: List<RoutineStop>, routines: List<Routine>, minute: Int): List<TimelineStop> {
    val byRoutine = stops.associateBy { it.routine?.id }
    // One chip a habit, however many Routines it is in.
    val chips = HashMap<HabitId, TimelineChip>()
    return routines.mapNotNull { routine ->
        val stop = byRoutine[routine.id]?.takeIf { it.total > 0 } ?: return@mapNotNull null
        val done = stop.complete
        TimelineStop(
            id = routine.id,
            name = routine.name,
            color = routine.color,
            time = routine.time?.start,
            featured = stop.featured && !done,
            done = done,
            status = status(stop, routine, minute),
            chips = stop.items.map { item ->
                chips.getOrPut(item.habit.id) {
                    TimelineChip(look = item.habit.look(), done = isFinished(item.habit.kind, item.value))
                }
            },
        )
    }
}

private fun status(stop: RoutineStop, routine: Routine, minute: Int): StopStatus {
    val start = routine.time?.start?.minuteOfDay
    return when {
        stop.complete -> StopStatus.Done

        stop.featured && stop.mark != StopMark.NOW && start != null && start > minute ->
            StopStatus.StartsIn(start - minute)

        stop.featured || stop.passed -> StopStatus.Left(stop.left)

        else -> StopStatus.Later
    }
}
