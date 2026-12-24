package com.habitspen.core.database

/**
 * SQL that replaces what `habits.db` holds with what the attached stage holds (04b §3.3, HP14).
 */
public object RestoreSql {
    /** Puts the stage file beside the open database, under the name `stage`. */
    public const val ATTACH: String = "ATTACH DATABASE ? AS stage"

    /** Lets the stage file go. */
    public const val DETACH: String = "DETACH DATABASE stage"

    /** Copies `categories`, every row waiting to upload and unknown to the server. */
    public const val COPY_ROUTINES: String =
        "INSERT INTO main.categories (id, name, color, position, start_time, end_time, icon, weekdays, " +
            "sound, vibration, updated_at, deleted, dirty, known) SELECT id, name, color, position, start_time, " +
            "end_time, icon, weekdays, sound, vibration, updated_at, deleted, 1, 0 FROM stage.categories"

    /** Copies `groups`, every row waiting to upload and unknown to the server. */
    public const val COPY_GROUPS: String =
        "INSERT INTO main.groups (id, name, position, updated_at, deleted, dirty, known) SELECT id, name, " +
            "position, updated_at, deleted, 1, 0 FROM stage.groups"

    /** Copies `habits`, every row waiting to upload and unknown to the server. */
    public const val COPY_HABITS: String =
        "INSERT INTO main.habits (id, category_id, category_ids, group_id, name, description, kind, weight, " +
            "schedule, reminder_time, color, icon, tile_size, position, start_date, archived_on, updated_at, " +
            "deleted, dirty, known) SELECT id, category_id, category_ids, group_id, name, description, kind, " +
            "weight, schedule, reminder_time, color, icon, tile_size, position, start_date, archived_on, " +
            "updated_at, deleted, 1, 0 FROM stage.habits"

    /** Copies `entries`, every row waiting to upload and unknown to the server. */
    public const val COPY_ENTRIES: String =
        "INSERT INTO main.entries (habit_id, day, value, note, updated_at, deleted, dirty, known) SELECT " +
            "habit_id, day, value, note, updated_at, deleted, 1, 0 FROM stage.entries"

    /** Copies `day_notes`, every row waiting to upload and unknown to the server. */
    public const val COPY_DAY_NOTES: String =
        "INSERT INTO main.day_notes (day, note, updated_at, deleted, dirty, known) SELECT day, note, " +
            "updated_at, deleted, 1, 0 FROM stage.day_notes"

    /** Copies `journals`, every row waiting to upload and unknown to the server. */
    public const val COPY_JOURNALS: String =
        "INSERT INTO main.journals (id, name, color, is_main, position, updated_at, deleted, dirty, known) " +
            "SELECT id, name, color, is_main, position, updated_at, deleted, 1, 0 FROM stage.journals"

    /** Copies `journal_entries`, every row waiting to upload and unknown to the server. */
    public const val COPY_JOURNAL_ENTRIES: String =
        "INSERT INTO main.journal_entries (id, journal_id, day, entry_at, title, body, mood, tags, habit_id, " +
            "category_id, prompt_text, source_label, updated_at, deleted, dirty, known) SELECT id, journal_id, " +
            "day, entry_at, title, body, mood, tags, habit_id, category_id, prompt_text, source_label, " +
            "updated_at, deleted, 1, 0 FROM stage.journal_entries"

    /** Copies `journal_prompts`, every row waiting to upload and unknown to the server. */
    public const val COPY_PROMPTS: String =
        "INSERT INTO main.journal_prompts (id, text, position, updated_at, deleted, dirty, known) SELECT id, " +
            "text, position, updated_at, deleted, 1, 0 FROM stage.journal_prompts"

    /** 1 when every table holds as many rows as the stage's. */
    public const val SAME_COUNTS: String =
        "SELECT (SELECT COUNT(*) FROM main.categories) = (SELECT COUNT(*) FROM stage.categories) AND (SELECT " +
            "COUNT(*) FROM main.groups) = (SELECT COUNT(*) FROM stage.groups) AND (SELECT COUNT(*) FROM " +
            "main.habits) = (SELECT COUNT(*) FROM stage.habits) AND (SELECT COUNT(*) FROM main.entries) = " +
            "(SELECT COUNT(*) FROM stage.entries) AND (SELECT COUNT(*) FROM main.day_notes) = (SELECT COUNT(*) " +
            "FROM stage.day_notes) AND (SELECT COUNT(*) FROM main.journals) = (SELECT COUNT(*) FROM " +
            "stage.journals) AND (SELECT COUNT(*) FROM main.journal_entries) = (SELECT COUNT(*) FROM " +
            "stage.journal_entries) AND (SELECT COUNT(*) FROM main.journal_prompts) = (SELECT COUNT(*) FROM " +
            "stage.journal_prompts)"

    internal val COPY_ALL: List<Prepared> = listOf(
        Prepared(COPY_ROUTINES) { it.prepare(COPY_ROUTINES) },
        Prepared(COPY_GROUPS) { it.prepare(COPY_GROUPS) },
        Prepared(COPY_HABITS) { it.prepare(COPY_HABITS) },
        Prepared(COPY_ENTRIES) { it.prepare(COPY_ENTRIES) },
        Prepared(COPY_DAY_NOTES) { it.prepare(COPY_DAY_NOTES) },
        Prepared(COPY_JOURNALS) { it.prepare(COPY_JOURNALS) },
        Prepared(COPY_JOURNAL_ENTRIES) { it.prepare(COPY_JOURNAL_ENTRIES) },
        Prepared(COPY_PROMPTS) { it.prepare(COPY_PROMPTS) },
    )

    internal val SAME: Prepared = Prepared(SAME_COUNTS) { it.prepare(SAME_COUNTS) }
}
