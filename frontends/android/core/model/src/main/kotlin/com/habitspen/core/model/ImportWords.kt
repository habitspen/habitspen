package com.habitspen.core.model

/** What an imported file can hold too much of (04b §3.4). */
public enum class CountedThing {
    /** Logged habit-days. */
    CHECK_INS,

    /** Journal entries. */
    JOURNAL_ENTRIES,

    /** Habits. */
    HABITS,

    /** Routines. */
    ROUTINES,

    /** Journals. */
    JOURNALS,
}

/** What an imported file turned out to have none of (04b §5). */
public enum class MissingData {
    /** A CSV file with no row below its header. */
    CSV_ROWS,

    /** A habits log with no row that names a day and a habit. */
    HABIT_ROWS,

    /** A journal with no row that has a day and a text. */
    JOURNAL_ROWS,

    /** A Loop `Checkmarks.csv` with no row below its header. */
    CHECKMARK_ROWS,

    /** A Loop export that names no habit. */
    LOOP_HABITS,
}
