package com.habitspen.core.data

import com.habitspen.core.domain.scoring.DayPoint
import com.habitspen.core.domain.scoring.DayView
import com.habitspen.core.domain.scoring.HabitLog
import com.habitspen.core.domain.scoring.HabitStats
import com.habitspen.core.domain.scoring.Streaks
import com.habitspen.core.model.Group
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalPrompt
import com.habitspen.core.model.Routine
import java.time.Clock
import java.time.LocalDate

internal data class SnapshotData(
    val revision: Long,
    val notesRevision: Long,
    val journalRevision: Long,
    val habits: List<Habit>,
    val routines: List<Routine>,
    val groups: List<Group>,
    val journals: List<Journal>,
    val prompts: List<JournalPrompt>,
    val logs: Map<HabitId, HabitLog>,
    val meta: StoreMeta,
    val diagnostics: StoreDiagnostics,
    val notedDays: Map<LocalDate, Set<HabitId>>,
)

/**
 * Immutable in-memory snapshot of the app's data at a single committed revision (04 §8.1,
 * stage-a.md §2.4).
 *
 * Lists and unchanged [HabitLog] instances keep their object identity (`===`) across incremental
 * patches, and derived figures consult the process's [Figures] cache when this snapshot is newest.
 */
public class Snapshot internal constructor(
    private val data: SnapshotData,
    private val figures: Figures,
    private val clock: Clock,
) {
    /** Monotonic revision incremented on every published snapshot. */
    public val revision: Long
        get() = data.revision

    /** Revision incremented when day notes or entry notes change. */
    public val notesRevision: Long
        get() = data.notesRevision

    /** Revision incremented when journals, prompts, or journal entries change. */
    public val journalRevision: Long
        get() = data.journalRevision

    /** All live habits (including archived) in Habit order. */
    public val habits: List<Habit>
        get() = data.habits

    /** All live routines in display order. */
    public val routines: List<Routine>
        get() = data.routines

    /** All live Groups in display order. */
    public val groups: List<Group>
        get() = data.groups

    /** All live journals in display order. */
    public val journals: List<Journal>
        get() = data.journals

    /** All live custom prompts in display order. */
    public val prompts: List<JournalPrompt>
        get() = data.prompts

    /** Logged entry values per habit, excluding note text. */
    public val logs: Map<HabitId, HabitLog>
        get() = data.logs

    /** Typed observable `meta` settings. */
    public val meta: StoreMeta
        get() = data.meta

    /** Diagnostics recorded when loading rows from SQLite. */
    public val diagnostics: StoreDiagnostics
        get() = data.diagnostics

    internal val notedDays: Map<LocalDate, Set<HabitId>>
        get() = data.notedDays

    /** Habits counting on [day] together with totals and note-presence flags. */
    public fun dayView(day: LocalDate): DayView = figures.dayViewFor(this, day)

    /** Daily score points for every calendar day from [start] to [end] inclusive. */
    public fun scores(start: LocalDate, end: LocalDate): List<DayPoint> = figures.scoresFor(this, start, end)

    /** Streaks, 7/30/90-day rates and averages, and total successes for every habit as of [today]. */
    public fun habitStats(today: LocalDate): Map<HabitId, HabitStats> = figures.habitStatsFor(this, today)

    /** Current and best streaks for every habit as of [day], backed by per-habit streak tables. */
    public fun streaksOn(day: LocalDate): Map<HabitId, Streaks> =
        figures.streaksOnFor(snapshot = this, day = day, clockToday = LocalDate.now(clock))

    /** Consecutive perfect (exact 100%) days immediately before [day], skipping nothing-due days. */
    public fun perfectRunBefore(day: LocalDate): Int = figures.perfectRunBeforeFor(this, day)

    /** Earliest habit start date or logged entry day, clamped to at most [today]. */
    public fun earliestDataDay(today: LocalDate): LocalDate = figures.earliestDataDayFor(this, today)
}
