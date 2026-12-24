package com.habitspen.feature.stats.habit

import com.habitspen.core.data.Snapshot
import com.habitspen.core.domain.scoring.HabitStats
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.JournalEntry
import com.habitspen.feature.stats.figures.shownPercent
import java.time.LocalDate
import java.time.YearMonth

/** What was chosen on the page; a null [month] is the current one, whatever month that is. */
internal data class HabitAsked(
    val today: LocalDate,
    val month: YearMonth? = null,
    val picked: LocalDate? = null,
    val draft: String? = null,
    val hasArrived: Boolean = false,
    val message: HabitMessage? = null,
)

/** What is read from the database for the page: the habit's notes and the entries linked to it. */
internal data class HabitRecords(val notes: List<Entry>, val entries: List<JournalEntry>)

/** The page's state from [snapshot], what was chosen and, once read, [records]. */
internal fun habitPageState(
    snapshot: Snapshot,
    habitId: HabitId,
    asked: HabitAsked,
    records: HabitRecords?,
): HabitPageUiState {
    val habit = snapshot.habits.firstOrNull { it.id == habitId } ?: return HabitPageUiState.Deleted
    val stats = snapshot.habitStats(asked.today)[habitId] ?: return HabitPageUiState.Deleted
    val log = snapshot.logs[habitId]
    val notes = records?.notes.orEmpty()
    val days = HabitDays(
        habit = habit,
        log = log,
        notes = notes.associate { it.day to it.note },
        today = asked.today,
    )
    val calendar = calendarOf(days, asked)
    return HabitPageUiState.Shown(
        header = headerOf(habit, snapshot),
        figures = figuresOf(habit, stats),
        calendar = calendar,
        completion = completionOf(habit, stats),
        notes = notes.map { HabitNote(day = it.day, value = log?.valueOn(it.day) ?: it.value, text = it.note) },
        entries = records?.entries.orEmpty(),
        // Only a logged day has a note to type.
        draft = asked.draft.takeIf { calendar.picked?.value != null },
        hasArrived = asked.hasArrived && records != null,
        message = asked.message,
    )
}

private fun headerOf(habit: Habit, snapshot: Snapshot): HabitHeader = HabitHeader(
    name = habit.name,
    kind = habit.kind,
    color = habit.color,
    icon = habit.icon,
    description = habit.description,
    weekdays = habit.currentWeekdays,
    importance = habit.importance,
    reminder = habit.reminderTime,
    since = habit.startDate,
    archivedOn = habit.archivedOn,
    // The snapshot holds the Routines in the order of the day.
    routines = snapshot.routines.filter { it.id in habit.routineIds }.map { RoutineChip(it.id, it.name, it.color) },
)

private fun figuresOf(habit: Habit, stats: HabitStats): HabitFigures {
    val month = if (habit.kind == HabitKind.PERCENT) stats.average30 else stats.rate30
    return HabitFigures(
        current = stats.streaks.current,
        best = stats.streaks.best,
        month = month?.let(::shownPercent),
        total = stats.totalDone,
    )
}

private fun completionOf(habit: Habit, stats: HabitStats): HabitCompletion {
    val isPercent = habit.kind == HabitKind.PERCENT
    return HabitCompletion(
        week = (if (isPercent) stats.average7 else stats.rate7)?.let(::shownPercent),
        month = (if (isPercent) stats.average30 else stats.rate30)?.let(::shownPercent),
        quarter = (if (isPercent) stats.average90 else stats.rate90)?.let(::shownPercent),
    )
}

private fun calendarOf(days: HabitDays, asked: HabitAsked): HabitCalendarState {
    val first = YearMonth.from(days.first)
    val last = YearMonth.from(asked.today)
    val shown = (asked.month ?: last).coerceIn(minimumValue = first, maximumValue = last)
    val months = listOf(shown.minusMonths(1), shown, shown.plusMonths(1))
        .filter { it in first..last }
        .map(days::month)
    val picked = months.first { it.month == shown }.days.firstOrNull { it.day == asked.picked && it.canPick }
    return HabitCalendarState(
        shown = shown,
        first = first,
        last = last,
        months = months,
        picked = picked,
        today = asked.today,
    )
}
