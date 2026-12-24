package com.habitspen.core.importer

import com.habitspen.core.model.BackupRecord
import com.habitspen.core.model.CountedThing
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.PromptId
import com.habitspen.core.model.RecordKind
import com.habitspen.core.model.RoutineId
import java.io.InputStream
import java.util.UUID

private const val LABEL = "Habits Pen JSON"

/**
 * Takes a backup file's records as new ones (04b §5.3): every ID replaced, links kept, Groups left
 * out, every change time now. The same old ID always gives the same new one, so no map is kept.
 */
private class RenamingSink(private val inner: ImportSink, private val stamp: ImportStamp) {
    private val salt = stamp.newId()
    private val counts = HashMap<RecordKind, Int>()
    private val groups = HashSet<String>()
    var tooMany: CountedThing? = null

    val sink: BackupSink = BackupSink(clear = ::clear, add = ::add)

    private fun clear(table: BackupTable) {
        counts.remove(table.kind)
        if (table.kind == RecordKind.GROUP) groups.clear()
        inner.records.clear(table)
    }

    private fun add(record: BackupRecord): Boolean {
        // A Group is checked like any row and then left behind.
        if (record is BackupRecord.OfGroup) return groups.add(record.value.id.value)
        if (!inner.add(renamed(record))) return false
        val counted = countedAs(record) ?: return true
        val count = counts.merge(counted.first, 1, Int::plus) ?: 1
        if (count <= ceilingOf(counted.second)) return true
        tooMany = counted.second
        return false
    }

    private fun countedAs(record: BackupRecord): Pair<RecordKind, CountedThing>? = when (record) {
        is BackupRecord.OfRoutine -> RecordKind.ROUTINE to CountedThing.ROUTINES
        is BackupRecord.OfHabit -> RecordKind.HABIT to CountedThing.HABITS
        is BackupRecord.OfEntry -> RecordKind.ENTRY to CountedThing.CHECK_INS
        is BackupRecord.OfJournal -> RecordKind.JOURNAL to CountedThing.JOURNALS
        is BackupRecord.OfJournalEntry -> RecordKind.JOURNAL_ENTRY to CountedThing.JOURNAL_ENTRIES
        is BackupRecord.OfGroup, is BackupRecord.OfDayNote, is BackupRecord.OfPrompt -> null
    }

    private fun renamed(record: BackupRecord): BackupRecord = when (record) {
        is BackupRecord.OfRoutine -> BackupRecord.OfRoutine(
            record.value.copy(id = routine(record.value.id), updatedAt = stamp.now),
        )

        is BackupRecord.OfHabit -> BackupRecord.OfHabit(
            record.value.copy(
                id = habit(record.value.id),
                routineIds = record.value.routineIds.map(::routine),
                groupId = null,
                updatedAt = stamp.now,
            ),
        )

        is BackupRecord.OfEntry -> BackupRecord.OfEntry(
            record.value.copy(habitId = habit(record.value.habitId), updatedAt = stamp.now),
        )

        is BackupRecord.OfDayNote -> BackupRecord.OfDayNote(record.value.copy(updatedAt = stamp.now))

        is BackupRecord.OfJournal -> BackupRecord.OfJournal(
            record.value.copy(id = journal(record.value.id), updatedAt = stamp.now),
        )

        is BackupRecord.OfJournalEntry -> BackupRecord.OfJournalEntry(
            record.value.copy(
                id = JournalEntryId(fresh(record.value.id.value)),
                journalId = record.value.journalId?.let(::journal),
                link = record.value.link?.let(::link),
                updatedAt = stamp.now,
            ),
        )

        is BackupRecord.OfPrompt -> BackupRecord.OfPrompt(
            record.value.copy(id = PromptId(fresh(record.value.id.value)), updatedAt = stamp.now),
        )

        is BackupRecord.OfGroup -> record
    }

    private fun link(link: JournalLink): JournalLink = when (link) {
        is JournalLink.ToHabit -> JournalLink.ToHabit(habit(link.habitId))
        is JournalLink.ToRoutine -> JournalLink.ToRoutine(routine(link.routineId))
    }

    private fun routine(id: RoutineId) = RoutineId(fresh(id.value))

    private fun habit(id: HabitId) = HabitId(fresh(id.value))

    private fun journal(id: JournalId) = JournalId(fresh(id.value))

    private fun fresh(old: String): String = UUID.nameUUIDFromBytes("$salt:$old".toByteArray()).toString()
}

/** Reads a Habits Pen JSON file to import it. */
internal fun readJsonImport(input: InputStream, sink: ImportSink, stamp: ImportStamp, onRow: () -> Unit): ImportRead {
    val renaming = RenamingSink(sink, stamp)
    val read = BackupReader(stamp.moment, renaming.sink).read(input, onRow)
    val over = renaming.tooMany
    if (over != null) return refused(tooMany(over))
    return when (read) {
        BackupRead.Complete -> ImportRead.Complete(label = LABEL, skippedRows = 0, needsLinkCheck = true)
        BackupRead.Unreadable -> refused(ImportProblem.NotABackup)
        BackupRead.NotText -> refused(ImportProblem.Unreadable)
        BackupRead.SourceFailed -> refused(ImportProblem.SourceFailed)
    }
}
