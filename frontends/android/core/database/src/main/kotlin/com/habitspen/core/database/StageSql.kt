package com.habitspen.core.database

import com.habitspen.core.model.BackupRecord
import com.habitspen.core.model.RecordKind

/**
 * SQL constants for the stage file and for copying it into `habits.db` (04b §3.3, HP14).
 */
public object StageSql {
    /** The stage survives no crash, so it keeps no journal. */
    public const val NO_JOURNAL: String = "PRAGMA journal_mode = OFF"

    /** The stage never waits for the disk. */
    public const val NO_SYNC: String = "PRAGMA synchronous = OFF"

    /** Looks for a Routine by its key. */
    public const val HOLDS_ROUTINE: String = "SELECT 1 FROM categories WHERE id = ?"

    /** Looks for a Group by its key. */
    public const val HOLDS_GROUP: String = "SELECT 1 FROM groups WHERE id = ?"

    /** Looks for a habit by its key. */
    public const val HOLDS_HABIT: String = "SELECT 1 FROM habits WHERE id = ?"

    /** Looks for a logged day by its key. */
    public const val HOLDS_ENTRY: String = "SELECT 1 FROM entries WHERE habit_id = ? AND day = ?"

    /** Looks for a day note by its key. */
    public const val HOLDS_DAY_NOTE: String = "SELECT 1 FROM day_notes WHERE day = ?"

    /** Looks for a journal by its key. */
    public const val HOLDS_JOURNAL: String = "SELECT 1 FROM journals WHERE id = ?"

    /** Looks for a journal entry by its key. */
    public const val HOLDS_JOURNAL_ENTRY: String = "SELECT 1 FROM journal_entries WHERE id = ?"

    /** Looks for a prompt by its key. */
    public const val HOLDS_PROMPT: String = "SELECT 1 FROM journal_prompts WHERE id = ?"

    /** A logged day of a habit that isn't in the file, or a value its kind doesn't take. */
    public const val ENTRY_WITHOUT_HABIT: String =
        "SELECT 1 FROM entries e LEFT JOIN habits h ON h.id = e.habit_id " +
            "WHERE h.id IS NULL OR (h.kind <> 'percent' AND e.value NOT IN (0, 100)) LIMIT 1"

    /** A habit in a Routine that isn't in the file. */
    public const val HABIT_WITHOUT_ROUTINE: String =
        "SELECT 1 FROM habits h, json_each(h.category_ids) j " +
            "WHERE NOT EXISTS (SELECT 1 FROM categories c WHERE c.id = j.value) LIMIT 1"

    /** A journal entry of a journal, habit or Routine that isn't in the file. */
    public const val JOURNAL_ENTRY_WITHOUT_TARGET: String =
        "SELECT 1 FROM journal_entries e WHERE " +
            "(e.journal_id IS NOT NULL AND e.journal_id NOT IN (SELECT id FROM journals)) OR " +
            "(e.habit_id IS NOT NULL AND e.habit_id NOT IN (SELECT id FROM habits)) OR " +
            "(e.category_id IS NOT NULL AND e.category_id NOT IN (SELECT id FROM categories)) LIMIT 1"

    /** Journals, and not exactly one main one. */
    public const val NOT_ONE_MAIN_JOURNAL: String =
        "SELECT 1 WHERE EXISTS (SELECT 1 FROM journals) " +
            "AND (SELECT COUNT(*) FROM journals WHERE is_main = 1) <> 1"

    /** Takes habits out of Groups that aren't in the file. */
    public const val UNGROUP_UNKNOWN: String =
        "UPDATE habits SET group_id = NULL WHERE group_id IS NOT NULL AND group_id NOT IN (SELECT id FROM groups)"

    /** Counts habits. */
    public const val COUNT_HABITS: String = "SELECT COUNT(*) FROM habits"

    /** Counts habits that aren't archived. */
    public const val COUNT_ACTIVE_HABITS: String = "SELECT COUNT(*) FROM habits WHERE archived_on IS NULL"

    /** Counts Routines. */
    public const val COUNT_ROUTINES: String = "SELECT COUNT(*) FROM categories"

    /** Counts Groups. */
    public const val COUNT_GROUPS: String = "SELECT COUNT(*) FROM groups"

    /** Counts logged habit-days. */
    public const val COUNT_ENTRIES: String = "SELECT COUNT(*) FROM entries"

    /** Counts day notes. */
    public const val COUNT_DAY_NOTES: String = "SELECT COUNT(*) FROM day_notes"

    /** Counts journals. */
    public const val COUNT_JOURNALS: String = "SELECT COUNT(*) FROM journals"

    /** Counts journals besides a main one. */
    public const val COUNT_OTHER_JOURNALS: String = "SELECT COUNT(*) FROM journals WHERE is_main = 0"

    /** Counts journal entries. */
    public const val COUNT_JOURNAL_ENTRIES: String = "SELECT COUNT(*) FROM journal_entries"

    /** Counts custom prompts. */
    public const val COUNT_PROMPTS: String = "SELECT COUNT(*) FROM journal_prompts"

    /** The most journal entries on one day. */
    public const val BUSIEST_DAY: String =
        "SELECT COUNT(*) AS n FROM journal_entries GROUP BY day ORDER BY n DESC LIMIT 1"

    internal val BROKEN_LINKS: List<Prepared> = listOf(
        Prepared(ENTRY_WITHOUT_HABIT) { it.prepare(ENTRY_WITHOUT_HABIT) },
        Prepared(HABIT_WITHOUT_ROUTINE) { it.prepare(HABIT_WITHOUT_ROUTINE) },
        Prepared(JOURNAL_ENTRY_WITHOUT_TARGET) { it.prepare(JOURNAL_ENTRY_WITHOUT_TARGET) },
        Prepared(NOT_ONE_MAIN_JOURNAL) { it.prepare(NOT_ONE_MAIN_JOURNAL) },
    )

    internal fun holds(record: BackupRecord): Prepared = when (record) {
        is BackupRecord.OfRoutine -> Prepared(HOLDS_ROUTINE) { it.prepare(HOLDS_ROUTINE) }
        is BackupRecord.OfGroup -> Prepared(HOLDS_GROUP) { it.prepare(HOLDS_GROUP) }
        is BackupRecord.OfHabit -> Prepared(HOLDS_HABIT) { it.prepare(HOLDS_HABIT) }
        is BackupRecord.OfEntry -> Prepared(HOLDS_ENTRY) { it.prepare(HOLDS_ENTRY) }
        is BackupRecord.OfDayNote -> Prepared(HOLDS_DAY_NOTE) { it.prepare(HOLDS_DAY_NOTE) }
        is BackupRecord.OfJournal -> Prepared(HOLDS_JOURNAL) { it.prepare(HOLDS_JOURNAL) }
        is BackupRecord.OfJournalEntry -> Prepared(HOLDS_JOURNAL_ENTRY) { it.prepare(HOLDS_JOURNAL_ENTRY) }
        is BackupRecord.OfPrompt -> Prepared(HOLDS_PROMPT) { it.prepare(HOLDS_PROMPT) }
    }

    internal fun deleteAll(kind: RecordKind): Prepared = when (kind) {
        RecordKind.ROUTINE -> Prepared(RoutineSql.DELETE_ALL) { it.prepare(RoutineSql.DELETE_ALL) }
        RecordKind.GROUP -> Prepared(GroupSql.DELETE_ALL) { it.prepare(GroupSql.DELETE_ALL) }
        RecordKind.HABIT -> Prepared(HabitSql.DELETE_ALL) { it.prepare(HabitSql.DELETE_ALL) }
        RecordKind.ENTRY -> Prepared(EntrySql.DELETE_ALL) { it.prepare(EntrySql.DELETE_ALL) }
        RecordKind.DAY_NOTE -> Prepared(DayNoteSql.DELETE_ALL) { it.prepare(DayNoteSql.DELETE_ALL) }
        RecordKind.JOURNAL -> Prepared(JournalSql.DELETE_ALL) { it.prepare(JournalSql.DELETE_ALL) }
        RecordKind.JOURNAL_ENTRY -> Prepared(JournalEntrySql.DELETE_ALL) { it.prepare(JournalEntrySql.DELETE_ALL) }
        RecordKind.PROMPT -> Prepared(JournalPromptSql.DELETE_ALL) { it.prepare(JournalPromptSql.DELETE_ALL) }
    }
}
