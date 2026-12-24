package com.habitspen.core.data

import com.habitspen.core.database.SnapshotReads
import com.habitspen.core.database.forEachDayNote
import com.habitspen.core.database.forEachEntry
import com.habitspen.core.database.forEachHabitRow
import com.habitspen.core.database.toHabit
import com.habitspen.core.importer.BackupMoment
import com.habitspen.core.importer.BackupTable
import com.habitspen.core.importer.BackupWriter
import com.habitspen.core.model.BackupRecord
import com.habitspen.core.model.HabitId

private const val SHOWN_WORDS = 40

/** A record that can't be written: saving stops and names it (choice C33). */
internal class CannotWrite(where: String) : RuntimeException(where)

private class Saving(private val writer: BackupWriter, private val stopIfCancelled: () -> Unit) {
    fun table(table: BackupTable, rows: () -> Unit) {
        writer.beginTable(table)
        rows()
        writer.endTable()
    }

    fun row(record: BackupRecord, where: () -> String) {
        stopIfCancelled()
        if (!writer.add(record)) throw CannotWrite(where())
    }
}

/**
 * Streams every live record into [out] in the file's order, one at a time. Null when the file is
 * whole, else the name of the record that can't be written.
 */
internal fun SnapshotReads.writeBackup(
    out: Appendable,
    moment: BackupMoment,
    exportedAt: String,
    stopIfCancelled: () -> Unit,
): String? {
    val writer = BackupWriter(out, moment)
    val saving = Saving(writer, stopIfCancelled)
    return try {
        writer.start(exportedAt)
        saveHabits(saving)
        saveJournals(saving)
        writer.finish()
        null
    } catch (broken: CannotWrite) {
        broken.message
    }
}

private fun SnapshotReads.saveHabits(saving: Saving) {
    val names = HashMap<HabitId, String>()
    saving.table(BackupTable.ROUTINES) {
        for (routine in routines()) saving.row(BackupRecord.OfRoutine(routine)) { routine.name }
    }
    saving.table(BackupTable.GROUPS) {
        for (group in groups()) saving.row(BackupRecord.OfGroup(group)) { group.name }
    }
    saving.table(BackupTable.HABITS) {
        forEachHabitRow { row ->
            val habit = row.toHabit() ?: throw CannotWrite(row.name)
            names[habit.id] = habit.name
            saving.row(BackupRecord.OfHabit(habit)) { habit.name }
        }
    }
    saving.table(BackupTable.ENTRIES) {
        forEachEntry { entry ->
            saving.row(BackupRecord.OfEntry(entry)) { "${names[entry.habitId]}, ${entry.day}" }
        }
    }
    saving.table(BackupTable.DAY_NOTES) {
        forEachDayNote { note -> saving.row(BackupRecord.OfDayNote(note)) { note.day.toString() } }
    }
}

private fun SnapshotReads.saveJournals(saving: Saving) {
    saving.table(BackupTable.JOURNALS) {
        for (kept in journals()) saving.row(BackupRecord.OfJournal(kept)) { kept.name }
    }
    saving.table(BackupTable.JOURNAL_ENTRIES) {
        journal.forEachEntry { entry ->
            saving.row(BackupRecord.OfJournalEntry(entry)) {
                entry.title.ifEmpty { entry.day.toString() }
            }
        }
    }
    saving.table(BackupTable.PROMPTS) {
        for (prompt in prompts()) {
            saving.row(BackupRecord.OfPrompt(prompt)) { prompt.text.take(SHOWN_WORDS) }
        }
    }
}
