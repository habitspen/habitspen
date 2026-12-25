package com.habitspen.core.database

/** Everything waits to go up, as new. */
internal object ResendSql {
    const val ROUTINES: String =
        "UPDATE categories SET dirty = 1, known = 0"

    const val GROUPS: String =
        "UPDATE groups SET dirty = 1, known = 0"

    const val HABITS: String =
        "UPDATE habits SET dirty = 1, known = 0"

    const val ENTRIES: String =
        "UPDATE entries SET dirty = 1, known = 0"

    const val DAY_NOTES: String =
        "UPDATE day_notes SET dirty = 1, known = 0"

    const val JOURNALS: String =
        "UPDATE journals SET dirty = 1, known = 0"

    const val PROMPTS: String =
        "UPDATE journal_prompts SET dirty = 1, known = 0"

    const val JOURNAL_ENTRIES: String =
        "UPDATE journal_entries SET dirty = 1, known = 0"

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

/** Removes what the server had confirmed. */
internal object DropCleanSql {
    const val ROUTINES: String =
        "DELETE FROM categories WHERE dirty = 0"

    const val GROUPS: String =
        "DELETE FROM groups WHERE dirty = 0"

    const val HABITS: String =
        "DELETE FROM habits WHERE dirty = 0"

    const val ENTRIES: String =
        "DELETE FROM entries WHERE dirty = 0"

    const val DAY_NOTES: String =
        "DELETE FROM day_notes WHERE dirty = 0"

    const val JOURNALS: String =
        "DELETE FROM journals WHERE dirty = 0"

    const val PROMPTS: String =
        "DELETE FROM journal_prompts WHERE dirty = 0"

    const val JOURNAL_ENTRIES: String =
        "DELETE FROM journal_entries WHERE dirty = 0"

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

/** What the server had confirmed is in doubt (`known = 2`) until it comes back. */
internal object DoubtSql {
    const val ROUTINES: String =
        "UPDATE categories SET known = 2 WHERE dirty = 0"

    const val GROUPS: String =
        "UPDATE groups SET known = 2 WHERE dirty = 0"

    const val HABITS: String =
        "UPDATE habits SET known = 2 WHERE dirty = 0"

    const val ENTRIES: String =
        "UPDATE entries SET known = 2 WHERE dirty = 0"

    const val DAY_NOTES: String =
        "UPDATE day_notes SET known = 2 WHERE dirty = 0"

    const val JOURNALS: String =
        "UPDATE journals SET known = 2 WHERE dirty = 0"

    const val PROMPTS: String =
        "UPDATE journal_prompts SET known = 2 WHERE dirty = 0"

    const val JOURNAL_ENTRIES: String =
        "UPDATE journal_entries SET known = 2 WHERE dirty = 0"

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

/** Removes what didn't come back. */
internal object DropDoubtfulSql {
    const val ROUTINES: String =
        "DELETE FROM categories WHERE known = 2 AND dirty = 0"

    const val GROUPS: String =
        "DELETE FROM groups WHERE known = 2 AND dirty = 0"

    const val HABITS: String =
        "DELETE FROM habits WHERE known = 2 AND dirty = 0"

    const val ENTRIES: String =
        "DELETE FROM entries WHERE known = 2 AND dirty = 0"

    const val DAY_NOTES: String =
        "DELETE FROM day_notes WHERE known = 2 AND dirty = 0"

    const val JOURNALS: String =
        "DELETE FROM journals WHERE known = 2 AND dirty = 0"

    const val PROMPTS: String =
        "DELETE FROM journal_prompts WHERE known = 2 AND dirty = 0"

    const val JOURNAL_ENTRIES: String =
        "DELETE FROM journal_entries WHERE known = 2 AND dirty = 0"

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

/** Removes deletion markers. */
internal object DropDeletedSql {
    const val ROUTINES: String =
        "DELETE FROM categories WHERE deleted = 1"

    const val GROUPS: String =
        "DELETE FROM groups WHERE deleted = 1"

    const val HABITS: String =
        "DELETE FROM habits WHERE deleted = 1"

    const val ENTRIES: String =
        "DELETE FROM entries WHERE deleted = 1"

    const val DAY_NOTES: String =
        "DELETE FROM day_notes WHERE deleted = 1"

    const val JOURNALS: String =
        "DELETE FROM journals WHERE deleted = 1"

    const val PROMPTS: String =
        "DELETE FROM journal_prompts WHERE deleted = 1"

    const val JOURNAL_ENTRIES: String =
        "DELETE FROM journal_entries WHERE deleted = 1"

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
