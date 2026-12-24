package com.habitspen.core.importer

import com.habitspen.core.model.BackupRecord
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.RoutineId

/**
 * Writes a backup file the way Flutter's `buildBackup` does (04b §3.1). Give it the lists in
 * [BackupTable]'s order: what a later row points at is cleared or left out when it wasn't written.
 */
public class BackupWriter(out: Appendable, private val moment: BackupMoment) {
    private val json = DartJsonWriter(out)
    private val routines = HashSet<RoutineId>()
    private val groups = HashSet<GroupId>()
    private val habits = HashSet<HabitId>()
    private val journals = HashSet<JournalId>()
    private var mainJournal: JournalId? = null

    /** The first lines of the file; [exportedAt] is UTC to the second. */
    public fun start(exportedAt: String) {
        json.beginObject()
        member(BackupFields.FORMAT, FieldValue.Text(BACKUP_FORMAT))
        member(BackupFields.VERSION, FieldValue.Number(BACKUP_VERSION.toString()))
        member(BackupFields.EXPORTED_AT, FieldValue.Text(exportedAt))
        member(BackupFields.USER, guestUser())
    }

    /** Opens one list. */
    public fun beginTable(table: BackupTable) {
        json.name(table.key)
        json.beginArray()
    }

    /** Closes the open list. */
    public fun endTable() {
        json.endArray()
    }

    /** Writes [row], or leaves it out as Flutter does; false when it breaks a rule of the file. */
    public fun add(row: BackupRecord): Boolean = when (row) {
        is BackupRecord.OfRoutine -> write(row.value.fields(moment), ::routineOf)
            .also { routines.add(row.value.id) }

        is BackupRecord.OfGroup -> write(row.value.fields(moment), ::groupOf).also { groups.add(row.value.id) }

        is BackupRecord.OfHabit -> write(live(row.value).fields(moment), ::habitOf).also { habits.add(row.value.id) }

        is BackupRecord.OfEntry ->
            row.value.habitId !in habits || write(row.value.fields(moment), ::entryOf)

        is BackupRecord.OfDayNote -> write(row.value.fields(moment), ::dayNoteOf)

        is BackupRecord.OfJournal -> {
            journals.add(row.value.id)
            if (row.value.isMain) mainJournal = row.value.id
            write(row.value.fields(moment), ::journalOf)
        }

        is BackupRecord.OfJournalEntry -> write(live(row.value).fields(moment), ::journalEntryOf)

        is BackupRecord.OfPrompt -> write(row.value.fields(moment), ::promptOf)
    }

    /** The parts a guest doesn't have, and the closing brace. */
    public fun finish() {
        for (name in EMPTY_LISTS) {
            json.name(name)
            json.beginArray()
            json.endArray()
        }
        json.endObject()
    }

    private fun live(habit: Habit): Habit = habit.copy(
        routineIds = habit.routineIds.filter { it in routines },
        groupId = habit.groupId?.takeIf { it in groups },
    )

    // An entry without a journal belongs to the main one.
    private fun live(entry: JournalEntry): JournalEntry = entry.copy(
        journalId = entry.journalId?.takeIf { it in journals } ?: mainJournal,
        link = entry.link?.takeIf { link ->
            when (link) {
                is JournalLink.ToHabit -> link.habitId in habits
                is JournalLink.ToRoutine -> link.routineId in routines
            }
        },
    )

    // Every row passes the reader's own rules on its way out: nothing unreadable is written.
    private inline fun write(
        fields: Map<String, FieldValue>,
        check: (Map<String, FieldValue>, BackupMoment) -> Any,
    ): Boolean {
        try {
            check(fields, moment)
        } catch (_: BadRow) {
            return false
        }
        json.beginObject()
        for ((name, value) in fields) member(name, value)
        json.endObject()
        return true
    }

    private fun member(name: String, value: FieldValue) {
        json.name(name)
        value(value)
    }

    private fun value(value: FieldValue) {
        when (value) {
            is FieldValue.Text -> json.text(value.text)

            is FieldValue.Number -> json.number(value.digits.toLong())

            is FieldValue.Flag -> json.bool(value.flag)

            is FieldValue.Items -> {
                json.beginArray()
                value.items.forEach(::value)
                json.endArray()
            }

            is FieldValue.Members -> {
                json.beginObject()
                for ((name, member) in value.members) member(name, member)
                json.endObject()
            }

            FieldValue.Empty, FieldValue.Wrong -> json.nullValue()
        }
    }

    private fun guestUser(): FieldValue = FieldValue.Members(
        linkedMapOf(
            BackupFields.EMAIL to FieldValue.Empty,
            BackupFields.DISPLAY_NAME to FieldValue.Text(""),
            BackupFields.CREATED_AT to FieldValue.Empty,
            BackupFields.EMAIL_CONFIRMED to FieldValue.Flag(false),
            BackupFields.NEW_SIGN_IN_EMAILS to FieldValue.Flag(false),
        ),
    )

    private companion object {
        val EMPTY_LISTS = listOf(
            BackupFields.DEVICES,
            BackupFields.EMAILED_LINKS,
            BackupFields.ACTIVITY,
            BackupFields.MCP_CONNECTIONS,
        )
    }
}
