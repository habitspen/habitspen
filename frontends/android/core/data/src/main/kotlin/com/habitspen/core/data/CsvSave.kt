package com.habitspen.core.data

import com.habitspen.core.database.SnapshotReads
import com.habitspen.core.database.forEachEntry
import com.habitspen.core.database.forEachHabitRow
import com.habitspen.core.database.toHabit
import com.habitspen.core.importer.HabitsCsv
import com.habitspen.core.importer.JournalCsv
import com.habitspen.core.model.Habit

/** Streams the habits log into [out]: by day, then habit, as the entries are stored. */
internal fun SnapshotReads.writeHabitsCsv(out: Appendable, stopIfCancelled: () -> Unit) {
    val habits = ArrayList<Habit>()
    forEachHabitRow { row -> row.toHabit()?.let(habits::add) }
    val csv = HabitsCsv(out = out, habits = habits, routines = routines(), groups = groups())
    forEachEntry { entry ->
        stopIfCancelled()
        csv.add(entry)
    }
}

/** Streams the journal into [out], newest first. */
internal fun SnapshotReads.writeJournalCsv(out: Appendable, stopIfCancelled: () -> Unit) {
    val csv = JournalCsv(out = out, journalNames = journals().associate { it.id to it.name })
    journal.forEachEntry { entry ->
        stopIfCancelled()
        csv.add(entry)
    }
}
