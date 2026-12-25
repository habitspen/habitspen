package com.habitspen.core.database

import androidx.sqlite.SQLiteStatement

private const val ROUTINE_COLUMNS = 12
private const val GROUP_COLUMNS = 5
private const val HABIT_COLUMNS = 18
private const val ENTRY_COLUMNS = 6
private const val DAY_NOTE_COLUMNS = 4
private const val JOURNAL_COLUMNS = 7
private const val PROMPT_COLUMNS = 5
private const val JOURNAL_ENTRY_COLUMNS = 14

/** A row waiting to go up. */
public class UnsentRow<out T>(
    /** The row, deletions included. */
    public val row: T,
    /** True when the server has had it before. */
    public val known: Boolean,
    /** Its place in the table, to go on from. */
    public val place: Long,
)

/**
 * Reads what waits to go up, one row at a time, until `visit` answers false. Each function starts
 * behind the place `after`, so a phone full of logs is read through once in a round and never held
 * in memory (stage-e-sync.md §4).
 */
public class UnsentReads internal constructor(private val cache: StatementCache) {
    /** Unsent Routines. */
    public fun routines(visit: (UnsentRow<RoutineRow>) -> Boolean): Unit =
        each(SyncedTable.ROUTINES, 0, ROUTINE_COLUMNS, ::readRoutineRow, visit)

    /** Unsent Groups. */
    public fun groups(visit: (UnsentRow<GroupRow>) -> Boolean): Unit =
        each(SyncedTable.GROUPS, 0, GROUP_COLUMNS, ::readGroupRow, visit)

    /** Unsent habits. */
    public fun habits(visit: (UnsentRow<HabitRow>) -> Boolean): Unit =
        each(SyncedTable.HABITS, 0, HABIT_COLUMNS, ::habitRowOf, visit)

    /** Unsent logs. */
    public fun entries(after: Long, visit: (UnsentRow<EntryRow>) -> Boolean): Unit =
        each(SyncedTable.ENTRIES, after, ENTRY_COLUMNS, ::entryRowOf, visit)

    /** Unsent day notes. */
    public fun dayNotes(visit: (UnsentRow<DayNoteRow>) -> Boolean): Unit =
        each(SyncedTable.DAY_NOTES, 0, DAY_NOTE_COLUMNS, ::dayNoteRowOf, visit)

    /** Unsent journals. */
    public fun journals(visit: (UnsentRow<JournalRow>) -> Boolean): Unit =
        each(SyncedTable.JOURNALS, 0, JOURNAL_COLUMNS, ::readJournalRow, visit)

    /** Unsent prompts. */
    public fun prompts(visit: (UnsentRow<JournalPromptRow>) -> Boolean): Unit =
        each(SyncedTable.PROMPTS, 0, PROMPT_COLUMNS, ::readJournalPromptRow, visit)

    /** Unsent journal entries. */
    public fun journalEntries(after: Long, visit: (UnsentRow<JournalEntryRow>) -> Boolean): Unit =
        each(SyncedTable.JOURNAL_ENTRIES, after, JOURNAL_ENTRY_COLUMNS, ::journalEntryRowOf, visit)

    /** How many rows wait, in all tables together. */
    public fun count(): Int =
        cache.singleIntOrNull(key = UnsentCountSql.COUNT, prepare = { it.prepare(UnsentCountSql.COUNT) }) ?: 0

    private fun <T> each(
        table: SyncedTable,
        after: Long,
        columns: Int,
        read: (SQLiteStatement) -> T,
        visit: (UnsentRow<T>) -> Boolean,
    ) {
        val statement = UnsentSql.all[table.ordinal]
        cache.use(key = statement.key, prepare = statement.make) { stmt ->
            stmt.bindLong(1, after)
            var wanted = true
            while (wanted && stmt.step()) {
                val row = UnsentRow(
                    row = read(stmt),
                    known = stmt.getInt(columns) > 0,
                    place = stmt.getLong(columns + 1),
                )
                wanted = visit(row)
            }
        }
    }
}

/** What waits to go up to the server. */
public val SnapshotReads.unsent: UnsentReads
    get() = UnsentReads(cache)

internal object UnsentCountSql {
    const val COUNT: String =
        "SELECT (SELECT COUNT(*) FROM categories WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM groups WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM habits WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM entries WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM day_notes WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM journals WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM journal_prompts WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM journal_entries WHERE dirty = 1)"
}
