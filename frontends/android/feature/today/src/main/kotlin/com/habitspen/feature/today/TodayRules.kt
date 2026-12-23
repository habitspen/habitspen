package com.habitspen.feature.today

import com.habitspen.core.domain.groups.liveGroupId
import com.habitspen.core.domain.scoring.isComplete
import com.habitspen.core.model.FIRST_DAY
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.weekdayIndex
import java.time.LocalDate
import java.time.YearMonth

private const val WEEKS_BACK = 53L
private const val WEEKS_AHEAD = 4L
private const val MOST_WEEKS_AHEAD = 10_000L
private const val MONTHS_BACK = 11L

/** The Monday of [day]'s week. */
internal fun mondayOf(day: LocalDate): LocalDate = day.minusDays(day.weekdayIndex.toLong())

/** The oldest week the strip goes to (`minWeekOffsetFor`): 53 weeks, or back to the first habit. */
internal fun firstWeek(today: LocalDate, habits: List<Habit>, selected: LocalDate): LocalDate {
    val usual = today.minusWeeks(WEEKS_BACK)
    val starts = habits.map { it.startDate } + selected
    val earliest = starts.filter { it >= FIRST_DAY }.minOrNull() ?: usual
    return mondayOf(minOf(a = earliest, b = usual).coerceAtLeast(FIRST_DAY))
}

/** The last week the strip goes to (`maxWeekOffsetFor`): 4 weeks ahead, or the shown day's. */
internal fun lastWeek(today: LocalDate, selected: LocalDate): LocalDate {
    val now = mondayOf(today)
    return mondayOf(selected).coerceIn(
        minimumValue = now.plusWeeks(WEEKS_AHEAD),
        maximumValue = now.plusWeeks(MOST_WEEKS_AHEAD),
    )
}

/** The oldest month of the calendar (`earliestCalendarMonthFor`). */
internal fun firstMonth(
    today: LocalDate,
    habits: List<Habit>,
    selected: LocalDate,
    earliestData: LocalDate,
): YearMonth {
    val days = habits.map { it.startDate } + selected + earliestData
    val earliest = days.filter { it >= FIRST_DAY }.minOrNull() ?: today
    val usual = YearMonth.from(today).minusMonths(MONTHS_BACK)
    return minOf(a = YearMonth.from(earliest), b = usual)
}

/**
 * The person's new order of all active habits: the day's Tiles, as they now stand in [visible],
 * take the places the day's Tiles had, and every other habit keeps its own.
 */
internal fun mergedOrder(active: List<HabitId>, visible: List<HabitId>): List<HabitId> {
    val moving = visible.toSet()
    val next = visible.filter { it in active }.iterator()
    return active.map { if (it in moving && next.hasNext()) next.next() else it }
}

/**
 * [habit] one place earlier or later among the Tiles it may stand between: those of its own Group
 * that are done, or not done, like itself. Null when there is no such place.
 */
internal fun steppedOrder(tiles: List<TodayTile>, habit: HabitId, by: Int): List<HabitId>? {
    val moved = tiles.firstOrNull { it.id == habit } ?: return null
    val part = tiles.filter { it.samePart(moved) }.map { it.id }
    val neighbour = part.getOrNull(part.indexOf(habit) + by) ?: return null
    val order = tiles.map { it.id }.toMutableList()
    val from = order.indexOf(habit)
    val to = order.indexOf(neighbour)
    order.removeAt(from)
    order.add(index = to, element = habit)
    return order
}

/** Which ways each Tile can go one place, for TalkBack: earlier (−1), later (1), both or neither. */
internal fun stepsOf(tiles: List<TodayTile>): Map<HabitId, List<Int>> = tiles
    .groupBy { it.group to isComplete(it.tile.value) }
    .values
    .flatMap { part ->
        part.mapIndexed { index, tile ->
            tile.id to listOfNotNull((-1).takeIf { index > 0 }, 1.takeIf { index < part.lastIndex })
        }
    }
    .toMap()

/** Tiles that may trade places in Edit layout. */
internal fun TodayTile.samePart(other: TodayTile): Boolean =
    group == other.group && isComplete(tile.value) == isComplete(other.tile.value)

/** The Group [habit] shows under, or null. */
internal fun shownGroup(habit: Habit, live: Set<GroupId>): GroupId? = liveGroupId(habit = habit, liveIds = live)
