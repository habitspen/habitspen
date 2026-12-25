package com.habitspen.core.database

/** What a row is to the sync: when it changed, whether it waits, whether the server has it. */
internal object SyncStateSql {
    const val ROUTINES: String =
        "SELECT updated_at, dirty, known FROM categories WHERE id = ?"

    const val GROUPS: String =
        "SELECT updated_at, dirty, known FROM groups WHERE id = ?"

    const val HABITS: String =
        "SELECT updated_at, dirty, known FROM habits WHERE id = ?"

    const val ENTRIES: String =
        "SELECT updated_at, dirty, known FROM entries WHERE habit_id = ? AND day = ?"

    const val DAY_NOTES: String =
        "SELECT updated_at, dirty, known FROM day_notes WHERE day = ?"

    const val JOURNALS: String =
        "SELECT updated_at, dirty, known FROM journals WHERE id = ?"

    const val PROMPTS: String =
        "SELECT updated_at, dirty, known FROM journal_prompts WHERE id = ?"

    const val JOURNAL_ENTRIES: String =
        "SELECT updated_at, dirty, known FROM journal_entries WHERE id = ?"

    /** In the order of [SyncedTable]. */
    val all: List<Prepared> = listOf(
        Prepared(ROUTINES) { it.prepare(ROUTINES) },
        Prepared(GROUPS) { it.prepare(GROUPS) },
        Prepared(HABITS) { it.prepare(HABITS) },
        Prepared(ENTRIES) { it.prepare(ENTRIES) },
        Prepared(DAY_NOTES) { it.prepare(DAY_NOTES) },
        Prepared(JOURNALS) { it.prepare(JOURNALS) },
        Prepared(PROMPTS) { it.prepare(PROMPTS) },
        Prepared(JOURNAL_ENTRIES) { it.prepare(JOURNAL_ENTRIES) },
    )
}

/** The server has the row as it was sent; one changed again since then stays unsent. */
internal object ConfirmSql {
    const val ROUTINES: String =
        "UPDATE categories SET dirty = 0, known = 1 WHERE id = ? AND updated_at = ?"

    const val GROUPS: String =
        "UPDATE groups SET dirty = 0, known = 1 WHERE id = ? AND updated_at = ?"

    const val HABITS: String =
        "UPDATE habits SET dirty = 0, known = 1 WHERE id = ? AND updated_at = ?"

    const val ENTRIES: String =
        "UPDATE entries SET dirty = 0, known = 1 WHERE habit_id = ? AND day = ? AND updated_at = ?"

    const val DAY_NOTES: String =
        "UPDATE day_notes SET dirty = 0, known = 1 WHERE day = ? AND updated_at = ?"

    const val JOURNALS: String =
        "UPDATE journals SET dirty = 0, known = 1 WHERE id = ? AND updated_at = ?"

    const val PROMPTS: String =
        "UPDATE journal_prompts SET dirty = 0, known = 1 WHERE id = ? AND updated_at = ?"

    const val JOURNAL_ENTRIES: String =
        "UPDATE journal_entries SET dirty = 0, known = 1 WHERE id = ? AND updated_at = ?"

    /** In the order of [SyncedTable]. */
    val all: List<Prepared> = listOf(
        Prepared(ROUTINES) { it.prepare(ROUTINES) },
        Prepared(GROUPS) { it.prepare(GROUPS) },
        Prepared(HABITS) { it.prepare(HABITS) },
        Prepared(ENTRIES) { it.prepare(ENTRIES) },
        Prepared(DAY_NOTES) { it.prepare(DAY_NOTES) },
        Prepared(JOURNALS) { it.prepare(JOURNALS) },
        Prepared(PROMPTS) { it.prepare(PROMPTS) },
        Prepared(JOURNAL_ENTRIES) { it.prepare(JOURNAL_ENTRIES) },
    )
}

/** Removes a refused row, unless it was changed again since it was sent. */
internal object RemoveSentSql {
    const val ROUTINES: String =
        "DELETE FROM categories WHERE id = ? AND updated_at = ?"

    const val GROUPS: String =
        "DELETE FROM groups WHERE id = ? AND updated_at = ?"

    const val HABITS: String =
        "DELETE FROM habits WHERE id = ? AND updated_at = ?"

    const val ENTRIES: String =
        "DELETE FROM entries WHERE habit_id = ? AND day = ? AND updated_at = ?"

    const val DAY_NOTES: String =
        "DELETE FROM day_notes WHERE day = ? AND updated_at = ?"

    const val JOURNALS: String =
        "DELETE FROM journals WHERE id = ? AND updated_at = ?"

    const val PROMPTS: String =
        "DELETE FROM journal_prompts WHERE id = ? AND updated_at = ?"

    const val JOURNAL_ENTRIES: String =
        "DELETE FROM journal_entries WHERE id = ? AND updated_at = ?"

    /** In the order of [SyncedTable]. */
    val all: List<Prepared> = listOf(
        Prepared(ROUTINES) { it.prepare(ROUTINES) },
        Prepared(GROUPS) { it.prepare(GROUPS) },
        Prepared(HABITS) { it.prepare(HABITS) },
        Prepared(ENTRIES) { it.prepare(ENTRIES) },
        Prepared(DAY_NOTES) { it.prepare(DAY_NOTES) },
        Prepared(JOURNALS) { it.prepare(JOURNALS) },
        Prepared(PROMPTS) { it.prepare(PROMPTS) },
        Prepared(JOURNAL_ENTRIES) { it.prepare(JOURNAL_ENTRIES) },
    )
}

/**
 * Rows waiting to go up, from a place in the table on: columns as each table's reader expects them,
 * then `known` and the place.
 */
internal object UnsentSql {
    const val ROUTINES: String =
        "SELECT id, name, color, position, start_time, end_time, icon, weekdays, sound, vibration, " +
            "updated_at, deleted, known, rowid FROM categories WHERE dirty = 1 AND rowid > ? ORDER BY " +
            "rowid"

    const val GROUPS: String =
        "SELECT id, name, position, updated_at, deleted, known, rowid FROM groups WHERE dirty = 1 AND " +
            "rowid > ? ORDER BY rowid"

    const val HABITS: String =
        "SELECT id, category_id, category_ids, group_id, name, description, kind, weight, schedule, " +
            "reminder_time, color, icon, tile_size, position, start_date, archived_on, updated_at, " +
            "deleted, known, rowid FROM habits WHERE dirty = 1 AND rowid > ? ORDER BY rowid"

    const val ENTRIES: String =
        "SELECT habit_id, day, value, note, updated_at, deleted, known, rowid FROM entries WHERE " +
            "dirty = 1 AND rowid > ? ORDER BY rowid"

    const val DAY_NOTES: String =
        "SELECT day, note, updated_at, deleted, known, rowid FROM day_notes WHERE dirty = 1 AND rowid " +
            "> ? ORDER BY rowid"

    const val JOURNALS: String =
        "SELECT id, name, color, is_main, position, updated_at, deleted, known, rowid FROM journals " +
            "WHERE dirty = 1 AND rowid > ? ORDER BY rowid"

    const val PROMPTS: String =
        "SELECT id, text, position, updated_at, deleted, known, rowid FROM journal_prompts WHERE " +
            "dirty = 1 AND rowid > ? ORDER BY rowid"

    const val JOURNAL_ENTRIES: String =
        "SELECT id, journal_id, day, entry_at, title, body, mood, tags, habit_id, category_id, " +
            "prompt_text, source_label, updated_at, deleted, known, rowid FROM journal_entries WHERE " +
            "dirty = 1 AND rowid > ? ORDER BY rowid"

    /** In the order of [SyncedTable]. */
    val all: List<Prepared> = listOf(
        Prepared(ROUTINES) { it.prepare(ROUTINES) },
        Prepared(GROUPS) { it.prepare(GROUPS) },
        Prepared(HABITS) { it.prepare(HABITS) },
        Prepared(ENTRIES) { it.prepare(ENTRIES) },
        Prepared(DAY_NOTES) { it.prepare(DAY_NOTES) },
        Prepared(JOURNALS) { it.prepare(JOURNALS) },
        Prepared(PROMPTS) { it.prepare(PROMPTS) },
        Prepared(JOURNAL_ENTRIES) { it.prepare(JOURNAL_ENTRIES) },
    )
}
