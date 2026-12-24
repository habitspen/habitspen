package com.habitspen.core.importer

import com.habitspen.core.domain.limits.MAX_HABIT_NAME
import com.habitspen.core.domain.limits.MAX_NOTE
import com.habitspen.core.domain.limits.MAX_ROUTINE_NAME
import com.habitspen.core.model.BackupRecord
import com.habitspen.core.model.CountedThing
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.MissingData
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.foldCase
import com.habitspen.core.model.takeCodePoints
import com.habitspen.core.model.trimWhiteSpace
import java.time.LocalDate

private const val LABEL = "Habits CSV"

private class HabitDraft(
    val id: HabitId,
    val name: String,
    val kind: HabitKind,
    val routine: RoutineId?,
    val position: Int,
    var firstDay: LocalDate,
)

/**
 * The habits log (04b §5.4). Routines are written as they appear and entries as they are read;
 * the habits go last, when each one's first day is known.
 */
internal class HabitsCsvImport(
    private val columns: CsvColumns,
    private val sink: ImportSink,
    private val stamp: ImportStamp,
) {
    private val routines = HashMap<String, RoutineId>()
    private val habits = LinkedHashMap<String, HabitDraft>()
    private var entries = 0
    private var skipped = 0

    fun read(first: List<String>, rows: CsvReader, onRow: () -> Unit): ImportRead {
        var row: List<String>? = first
        while (row != null) {
            onRow()
            val problem = take(row)
            if (problem != null) return refused(problem)
            row = rows.nextRow()
        }
        if (habits.isEmpty()) return refused(ImportProblem.NoData(MissingData.HABIT_ROWS))
        habits.values.forEach { sink.add(BackupRecord.OfHabit(habitOf(it))) }
        return ImportRead.Complete(label = LABEL, skippedRows = skipped)
    }

    private fun take(row: List<String>): ImportProblem? {
        val day = csvDay(columns.cell(row, "date").orEmpty().trimWhiteSpace(), stamp.moment)
        val name = columns.cell(row, "habit").orEmpty().trimWhiteSpace()
        if (day == null || name.isEmpty()) {
            skipped++
            return null
        }
        val routineName = columns.cell(row, "routine").orEmpty().trimWhiteSpace()
        val routine = if (routineName.isEmpty()) null else routineOf(routineName)
        if (routineName.isNotEmpty() && routine == null) return tooMany(CountedThing.ROUTINES)
        val habit = draftOf(name = name, row = row, routine = routine, day = day)
            ?: return tooMany(CountedThing.HABITS)
        if (day.isBefore(habit.firstDay)) habit.firstDay = day
        return log(habit, day, row)
    }

    // Null when there is no room for another Routine.
    private fun routineOf(name: String): RoutineId? {
        val key = nameKey(name)
        val known = routines[key]
        if (known != null || routines.size >= ceilingOf(CountedThing.ROUTINES)) return known
        val id = RoutineId(stamp.newId())
        val routine = Routine(
            id = id,
            name = name.takeCodePoints(MAX_ROUTINE_NAME),
            position = routines.size,
            updatedAt = stamp.now,
        )
        sink.add(BackupRecord.OfRoutine(routine))
        routines[key] = id
        return id
    }

    // Kind and Routine come from a habit's first row. Null when there is no room for another habit.
    private fun draftOf(name: String, row: List<String>, routine: RoutineId?, day: LocalDate): HabitDraft? {
        val key = nameKey(name)
        val known = habits[key]
        if (known != null || habits.size >= ceilingOf(CountedThing.HABITS)) return known
        val word = columns.cell(row, "kind")?.trimWhiteSpace()?.foldCase()
        val draft = HabitDraft(
            id = HabitId(stamp.newId()),
            name = name.takeCodePoints(MAX_HABIT_NAME),
            kind = HabitKind.entries.firstOrNull { it.wire == word } ?: HabitKind.CHECK,
            routine = routine,
            position = habits.size,
            firstDay = day,
        )
        habits[key] = draft
        return draft
    }

    // The first row for a habit and day wins; later ones are passed over.
    private fun log(habit: HabitDraft, day: LocalDate, row: List<String>): ImportProblem? {
        val entry = Entry(
            habitId = habit.id,
            day = day,
            value = csvValue(columns.cell(row, "value") ?: "100", habit.kind),
            note = columns.cell(row, "note").orEmpty().trimWhiteSpace().takeCodePoints(MAX_NOTE),
            updatedAt = stamp.now,
        )
        if (sink.add(BackupRecord.OfEntry(entry))) entries++
        return if (entries > ceilingOf(CountedThing.CHECK_INS)) tooMany(CountedThing.CHECK_INS) else null
    }

    private fun habitOf(draft: HabitDraft): Habit = Habit(
        id = draft.id,
        name = draft.name,
        kind = draft.kind,
        startDate = draft.firstDay,
        schedule = listOf(ScheduleSegment(start = draft.firstDay, weekdays = WeekdayMask.EVERY_DAY)),
        routineIds = listOfNotNull(draft.routine),
        position = draft.position,
        updatedAt = stamp.now,
    )
}
