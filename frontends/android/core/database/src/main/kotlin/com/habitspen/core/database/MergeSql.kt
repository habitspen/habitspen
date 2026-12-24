package com.habitspen.core.database

/** SQL that adds an attached stage's records to what `habits.db` holds (04b §5.7, HP14). */
public object MergeSql {
    /** Habits on the phone that aren't archived. */
    public const val COUNT_ACTIVE_HABITS: String =
        "SELECT COUNT(*) FROM main.habits WHERE deleted = 0 AND archived_on IS NULL"

    /** Habits on the phone. */
    public const val COUNT_HABITS: String = "SELECT COUNT(*) FROM main.habits WHERE deleted = 0"

    /** Routines on the phone. */
    public const val COUNT_ROUTINES: String = "SELECT COUNT(*) FROM main.categories WHERE deleted = 0"

    /** Journals on the phone. */
    public const val COUNT_JOURNALS: String = "SELECT COUNT(*) FROM main.journals WHERE deleted = 0"

    /** Journal rows on the phone, deletion markers included. */
    public const val COUNT_STORED_JOURNALS: String = "SELECT COUNT(*) FROM main.journals"

    /** Journal entries on the phone. */
    public const val COUNT_JOURNAL_ENTRIES: String =
        "SELECT COUNT(*) FROM main.journal_entries WHERE deleted = 0"

    /** Custom prompts on the phone. */
    public const val COUNT_PROMPTS: String = "SELECT COUNT(*) FROM main.journal_prompts WHERE deleted = 0"

    /** Logged habit-days on the phone, deletion markers included, as the server counts them. */
    public const val COUNT_STORED_ENTRIES: String = "SELECT COUNT(*) FROM main.entries"

    /** The most journal entries any day of the stage would have after adding it. */
    public const val BUSIEST_MERGED_DAY: String =
        "SELECT COUNT(*) AS n FROM (SELECT day FROM main.journal_entries WHERE deleted = 0 " +
            "UNION ALL SELECT day FROM stage.journal_entries) " +
            "WHERE day IN (SELECT day FROM stage.journal_entries) GROUP BY day ORDER BY n DESC LIMIT 1"

    /** A day note for a day that has one replaces it. */
    public const val ADD_DAY_NOTES: String =
        "INSERT OR REPLACE INTO main.day_notes (day, note, updated_at, deleted, dirty, known) " +
            "SELECT day, note, updated_at, deleted, 1, 0 FROM stage.day_notes"

    /** The file's main journal stays behind: the phone's takes its entries. */
    public const val ADD_OTHER_JOURNALS: String =
        "INSERT INTO main.journals (id, name, color, is_main, position, updated_at, deleted, dirty, known) " +
            "SELECT id, name, color, is_main, position, updated_at, deleted, 1, 0 FROM stage.journals " +
            "WHERE is_main = 0"

    /** Entries of the file's main journal, or of none, go into the phone's main journal. */
    public const val ADD_JOURNAL_ENTRIES: String =
        "INSERT INTO main.journal_entries (id, journal_id, day, entry_at, title, body, mood, tags, habit_id, " +
            "category_id, prompt_text, source_label, updated_at, deleted, dirty, known) SELECT id, " +
            "CASE WHEN journal_id IS NULL OR journal_id IN (SELECT id FROM stage.journals WHERE is_main = 1) " +
            "THEN (SELECT id FROM main.journals WHERE is_main = 1 AND deleted = 0 ORDER BY id LIMIT 1) " +
            "ELSE journal_id END, day, entry_at, title, body, mood, tags, habit_id, category_id, prompt_text, " +
            "source_label, updated_at, deleted, 1, 0 FROM stage.journal_entries"

    internal val ADD_ALL: List<Prepared> = listOf(
        Prepared(RestoreSql.COPY_ROUTINES) { it.prepare(RestoreSql.COPY_ROUTINES) },
        Prepared(RestoreSql.COPY_HABITS) { it.prepare(RestoreSql.COPY_HABITS) },
        Prepared(RestoreSql.COPY_ENTRIES) { it.prepare(RestoreSql.COPY_ENTRIES) },
        Prepared(ADD_DAY_NOTES) { it.prepare(ADD_DAY_NOTES) },
        Prepared(ADD_OTHER_JOURNALS) { it.prepare(ADD_OTHER_JOURNALS) },
        Prepared(ADD_JOURNAL_ENTRIES) { it.prepare(ADD_JOURNAL_ENTRIES) },
        Prepared(RestoreSql.COPY_PROMPTS) { it.prepare(RestoreSql.COPY_PROMPTS) },
    )
}
