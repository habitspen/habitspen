package com.habitspen.feature.today

import com.habitspen.core.data.Snapshot
import com.habitspen.core.domain.scoring.DayItem
import com.habitspen.core.domain.scoring.DayView
import com.habitspen.core.domain.scoring.TileStreak
import com.habitspen.core.domain.scoring.isComplete
import com.habitspen.core.domain.scoring.perfectStreakOn
import com.habitspen.core.domain.scoring.streakBefore
import com.habitspen.core.domain.scoring.tileStreak
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.minuteOfDay
import com.habitspen.core.ui.tile.HabitTileState
import com.habitspen.core.ui.week.WeekDayState
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.math.roundToInt

private const val DAYS_IN_WEEK = 7L

/** How many weeks to each side are worked out ahead, so a swipe never shows an empty week. */
private const val WEEKS_READY = 2L

/** Today as it is before the store is open: the right day, and nothing on it. */
internal fun emptyToday(today: LocalDate): TodayUiState {
    val monday = mondayOf(today)
    return TodayUiState(
        day = today,
        today = today,
        score = DayScore(),
        weeks = TodayWeeks(
            shown = monday,
            first = monday,
            last = monday,
            days = mapOf(monday to blankWeek(monday = monday, today = today)),
            earliestMonth = YearMonth.from(today),
        ),
    )
}

/** What Today shows of [snapshot] on [day], with the week of [monday] in the strip. */
internal fun todayContent(snapshot: Snapshot, now: LocalDateTime, day: LocalDate, monday: LocalDate): TodayUiState {
    val today = now.toLocalDate()
    val isFuture = day.isAfter(today)
    val view = snapshot.dayView(day)
    val tiles = todayTiles(snapshot = snapshot, view = view, day = day, today = today)
    return TodayUiState(
        day = day,
        today = today,
        score = scoreOf(snapshot = snapshot, view = view, isFuture = isFuture),
        weeks = weeksOf(snapshot = snapshot, today = today, day = day, monday = monday),
        routines = routineCards(
            view = view,
            routines = snapshot.routines,
            minute = now.toLocalTime().minuteOfDay.takeIf { day == today },
            isFuture = isFuture,
        ),
        grid = TodayTiles(
            tiles = tiles,
            groups = snapshot.groups.map {
                TodayGroup(id = it.id, name = it.name, folded = it.id in snapshot.meta.todayFoldedGroups)
            },
            completedFolded = snapshot.meta.todayCompletedFolded,
        ),
        empty = when {
            tiles.isNotEmpty() -> null
            snapshot.habits.any { !it.isArchived } -> TodayEmpty.NOTHING_SCHEDULED
            else -> TodayEmpty.NO_HABITS
        },
        lastLeft = if (day == today) lastLeft(view) else null,
    )
}

/** The only habit of [view] that isn't at 100%, or null when there are more, or none. */
internal fun lastLeft(view: DayView): HabitId? =
    view.items.filter { !isComplete(it.value) }.let { if (it.size == 1) it.first().habit.id else null }

/** The Tiles of [view], in the order they stand in. */
internal fun todayTiles(snapshot: Snapshot, view: DayView, day: LocalDate, today: LocalDate): List<TodayTile> {
    val live = snapshot.groups.mapTo(HashSet()) { it.id }
    return view.items.map { item ->
        TodayTile(
            tile = tileOf(snapshot = snapshot, item = item, day = day, today = today),
            group = shownGroup(habit = item.habit, live = live),
        )
    }
}

private fun tileOf(snapshot: Snapshot, item: DayItem, day: LocalDate, today: LocalDate): HabitTileState {
    val habit = item.habit.id
    val isFuture = day.isAfter(today)
    val current = if (day < today) {
        snapshot.streaksOn(day)[habit]?.current
    } else {
        snapshot.habitStats(today)[habit]?.streaks?.current
    } ?: 0
    val value = item.value.takeUnless { isFuture }
    val before = streakBefore(kind = item.habit.kind, currentStreak = current, value = value)
    return HabitTileState(
        id = habit,
        name = item.habit.name,
        kind = item.habit.kind,
        color = item.habit.color,
        icon = item.habit.icon,
        wide = item.habit.tileSize == TileSize.WIDE,
        value = value,
        streak = if (isFuture) {
            TileStreak(count = current, lit = false)
        } else {
            tileStreak(kind = item.habit.kind, streakBefore = before, value = value)
        },
        streakBefore = before,
    )
}

private fun scoreOf(snapshot: Snapshot, view: DayView, isFuture: Boolean): DayScore {
    if (isFuture) return DayScore()
    return DayScore(
        score = view.totals.score.takeIf { view.totals.due > 0 },
        perfect = view.totals.isPerfect,
        streak = perfectStreakOn(view = view, runBefore = snapshot.perfectRunBefore(view.day)),
    )
}

private fun weeksOf(snapshot: Snapshot, today: LocalDate, day: LocalDate, monday: LocalDate): TodayWeeks {
    val from = monday.minusWeeks(WEEKS_READY)
    val to = monday.plusWeeks(WEEKS_READY).plusDays(DAYS_IN_WEEK - 1)
    val points = if (from.isAfter(today)) {
        emptyMap()
    } else {
        snapshot.scores(start = from, end = minOf(a = to, b = today)).associateBy { it.day }
    }
    val weeks = generateSequence(from) { it.plusWeeks(1) }.takeWhile { it <= to }
    return TodayWeeks(
        shown = monday,
        first = firstWeek(today = today, habits = snapshot.habits, selected = day),
        last = lastWeek(today = today, selected = day),
        days = weeks.associateWith { start ->
            blankWeek(monday = start, today = today).map { blank ->
                val totals = points[blank.day]?.totals ?: return@map blank
                blank.copy(score = (totals.score ?: 0.0).roundToInt(), perfect = totals.isPerfect)
            }
        },
        earliestMonth = firstMonth(
            today = today,
            habits = snapshot.habits,
            selected = day,
            earliestData = snapshot.earliestDataDay(today),
        ),
    )
}

/** A week with no score in it: one that is still to come, or not worked out yet. */
internal fun blankWeek(monday: LocalDate, today: LocalDate): List<WeekDayState> = (0 until DAYS_IN_WEEK).map {
    val day = monday.plusDays(it)
    WeekDayState(
        day = day,
        isFuture = day.isAfter(today),
        isToday = day == today,
        score = 0,
        perfect = false,
        otherYear = day.year != today.year,
    )
}
