package com.habitspen.core.database

/**
 * An ID refused as already in use is replaced together with every reference to it. Each statement
 * binds the new ID at 1 and the old at 2. A child accepted without its link needs a newer stamp so
 * that the echo in this very reply cannot undo the repair.
 */
internal object CopyIdSql {
    private const val NEW_ID = " SET id = ?1 WHERE id = ?2 AND known = 0 AND dirty = 1 AND deleted = 0"
    private const val LINK = ", dirty = 1, updated_at = updated_at + 1 WHERE "
    private const val ROUTINE = "UPDATE categories" + NEW_ID
    private const val GROUP = "UPDATE groups" + NEW_ID
    private const val HABIT = "UPDATE habits" + NEW_ID
    private const val JOURNAL = "UPDATE journals" + NEW_ID
    private const val PROMPT = "UPDATE journal_prompts" + NEW_ID
    private const val ENTRY = "UPDATE journal_entries" + NEW_ID

    private const val ROUTINES_OF_HABIT =
        "UPDATE habits SET category_id = CASE WHEN category_id = ?2 THEN ?1 ELSE category_id END, " +
            "category_ids = replace(category_ids, json_quote(?2), json_quote(?1))" +
            LINK + "category_id = ?2 OR instr(category_ids, json_quote(?2)) > 0"
    private const val GROUP_OF_HABIT = "UPDATE habits SET group_id = ?1" + LINK + "group_id = ?2"
    private const val LOGS = "UPDATE entries SET habit_id = ?1, dirty = 1, known = 0 WHERE habit_id = ?2"
    private const val ROUTINE_LINK = "UPDATE journal_entries SET category_id = ?1" + LINK + "category_id = ?2"
    private const val HABIT_LINK = "UPDATE journal_entries SET habit_id = ?1" + LINK + "habit_id = ?2"
    private const val JOURNAL_LINK = "UPDATE journal_entries SET journal_id = ?1" + LINK + "journal_id = ?2"
    private const val LAST_JOURNAL = "UPDATE meta SET value = ?1 WHERE key = 'last_journal_id' AND value = ?2"
    private const val FOLDED =
        "UPDATE meta SET value = replace(value, json_quote(?2), json_quote(?1)) " +
            "WHERE key IN ('today_folded_groups', 'tiles_folded_groups')"

    /** First statement changes the row itself. Run the rest only if that row was still here and new. */
    val byTable: Map<SyncedTable, List<Prepared>> = mapOf(
        SyncedTable.ROUTINES to listOf(
            Prepared(ROUTINE) { it.prepare(ROUTINE) },
            Prepared(ROUTINES_OF_HABIT) { it.prepare(ROUTINES_OF_HABIT) },
            Prepared(ROUTINE_LINK) { it.prepare(ROUTINE_LINK) },
        ),
        SyncedTable.GROUPS to listOf(
            Prepared(GROUP) { it.prepare(GROUP) },
            Prepared(GROUP_OF_HABIT) { it.prepare(GROUP_OF_HABIT) },
            Prepared(FOLDED) { it.prepare(FOLDED) },
        ),
        SyncedTable.HABITS to listOf(
            Prepared(HABIT) { it.prepare(HABIT) },
            Prepared(LOGS) { it.prepare(LOGS) },
            Prepared(HABIT_LINK) { it.prepare(HABIT_LINK) },
        ),
        SyncedTable.JOURNALS to listOf(
            Prepared(JOURNAL) { it.prepare(JOURNAL) },
            Prepared(JOURNAL_LINK) { it.prepare(JOURNAL_LINK) },
            Prepared(LAST_JOURNAL) { it.prepare(LAST_JOURNAL) },
        ),
        SyncedTable.PROMPTS to listOf(Prepared(PROMPT) { it.prepare(PROMPT) }),
        SyncedTable.JOURNAL_ENTRIES to listOf(Prepared(ENTRY) { it.prepare(ENTRY) }),
    )
}
