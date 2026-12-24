package com.habitspen.feature.stats.habit

import com.habitspen.core.domain.scoring.HabitLog
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.Mood
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

internal val SAMPLE_TODAY: LocalDate = LocalDate.of(2026, 11, 25)
private val SAMPLE_START: LocalDate = LocalDate.of(2026, 10, 12)

private const val NOTE = "A good chapter"

private val habit = Habit(
    id = HabitId("h"),
    name = "Read",
    kind = HabitKind.CHECK,
    startDate = SAMPLE_START,
    schedule = listOf(ScheduleSegment(SAMPLE_START, WeekdayMask.EVERY_DAY)),
)

/** Every day done but each fifth, up to yesterday. */
private val log = HabitLog.of(
    (1L..40L).filter { it % 5 != 0L }.associate { SAMPLE_TODAY.minusDays(it) to 100 },
)

/** The page on [SAMPLE_TODAY] with something in every card. */
internal fun samplePage(
    picked: LocalDate? = null,
    draft: String? = null,
    archivedOn: LocalDate? = null,
): HabitPageUiState.Shown {
    val notes = mapOf(SAMPLE_TODAY.minusDays(1) to NOTE)
    // The picked day has no note yet, so the page offers to add one.
    val days = HabitDays(
        habit = habit,
        log = log,
        notes = if (picked == null) notes else emptyMap(),
        today = SAMPLE_TODAY,
    )
    val month = YearMonth.from(SAMPLE_TODAY)
    val months = listOf(month.minusMonths(1), month).map(days::month)
    return HabitPageUiState.Shown(
        header = HabitHeader(
            name = "Read",
            kind = HabitKind.CHECK,
            color = ColorKey.BLUE,
            icon = IconKey.AUTOMATIC,
            description = "Twenty pages before bed",
            weekdays = WeekdayMask.EVERY_DAY,
            importance = Importance.HIGH,
            reminder = LocalTime.of(7, 30),
            since = SAMPLE_START,
            archivedOn = archivedOn,
            routines = listOf(RoutineChip(id = RoutineId("r"), name = "Evening", color = ColorKey.PURPLE)),
        ),
        figures = HabitFigures(current = 5, best = 12, month = 80, total = 33),
        calendar = HabitCalendarState(
            shown = month,
            first = month.minusMonths(1),
            last = month,
            months = months,
            picked = months.last().days.firstOrNull { it.day == picked },
            today = SAMPLE_TODAY,
        ),
        completion = HabitCompletion(week = 86, month = 80, quarter = null),
        notes = listOf(HabitNote(day = SAMPLE_TODAY.minusDays(1), value = 100, text = NOTE)),
        entries = listOf(
            JournalEntry(
                id = JournalEntryId("e"),
                journalId = null,
                day = SAMPLE_TODAY.minusDays(3),
                entryAt = Instant.parse("2026-11-22T20:00:00Z"),
                body = "Read **two** chapters.\n- the first slowly\n- the second in one go",
                title = "Slow evening",
                mood = Mood.GOOD,
            ),
        ),
        draft = draft,
        hasArrived = true,
        message = null,
    )
}
