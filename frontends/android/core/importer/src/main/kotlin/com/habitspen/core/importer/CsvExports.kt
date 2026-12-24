package com.habitspen.core.importer

import com.habitspen.core.model.Entry
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId

private val HABIT_HEADER = listOf("date", "habit", "routine", "kind", "value", "note", "group")
private val JOURNAL_HEADER = listOf("date", "journal", "title", "body", "mood", "tags")

// What a journal that isn't there is called.
private const val GONE_JOURNAL = "Journal"

/** The habits log as a spreadsheet: a line for each logged day, given by day and then habit. */
public class HabitsCsv(out: Appendable, habits: List<Habit>, routines: List<Routine>, groups: List<Group>) {
    private val csv = CsvWriter(out)
    private val habitById: Map<HabitId, Habit> = habits.associateBy { it.id }
    private val routineNames: Map<RoutineId, String> = routines.associate { it.id to it.name }
    private val groupNames: Map<GroupId, String> = groups.associate { it.id to it.name }

    init {
        csv.header(HABIT_HEADER)
    }

    /** The line for [entry]; none when its habit isn't there. */
    public fun add(entry: Entry) {
        val habit = habitById[entry.habitId] ?: return
        csv.line(
            listOf(
                entry.day.toString(),
                habit.name,
                habit.routineIds.mapNotNull { routineNames[it] }.joinToString("; "),
                habit.kind.wire,
                entry.value.toString(),
                entry.note,
                habit.groupId?.let { groupNames[it] }.orEmpty(),
            ),
        )
    }
}

/** The journal as a spreadsheet: a line for each entry, given newest first. */
public class JournalCsv(out: Appendable, journalNames: Map<JournalId, String>) {
    private val csv = CsvWriter(out)
    private val names = journalNames

    init {
        csv.header(JOURNAL_HEADER)
    }

    /** The line for [entry]. */
    public fun add(entry: JournalEntry) {
        csv.line(
            listOf(
                entry.day.toString(),
                entry.journalId?.let { names[it] } ?: GONE_JOURNAL,
                entry.title,
                entry.body,
                entry.mood?.wire.orEmpty(),
                entry.tags.joinToString(", "),
            ),
        )
    }
}
