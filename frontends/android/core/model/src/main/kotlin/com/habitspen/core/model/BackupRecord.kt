package com.habitspen.core.model

/** The kinds of record a person's data is made of, in the order a backup file lists them. */
public enum class RecordKind {
    /** A Routine. */
    ROUTINE,

    /** A Group. */
    GROUP,

    /** A habit. */
    HABIT,

    /** A logged day of a habit. */
    ENTRY,

    /** A day note. */
    DAY_NOTE,

    /** A journal. */
    JOURNAL,

    /** A journal entry. */
    JOURNAL_ENTRY,

    /** A custom journal prompt. */
    PROMPT,
}

/** One record on its way into or out of a file: what readers, writers and the stage pass on. */
public sealed interface BackupRecord {
    /** A Routine. */
    public data class OfRoutine(
        /** The record. */
        val value: Routine,
    ) : BackupRecord

    /** A Group. */
    public data class OfGroup(
        /** The record. */
        val value: Group,
    ) : BackupRecord

    /** A habit. */
    public data class OfHabit(
        /** The record. */
        val value: Habit,
    ) : BackupRecord

    /** A logged day of a habit. */
    public data class OfEntry(
        /** The record. */
        val value: Entry,
    ) : BackupRecord

    /** A day note. */
    public data class OfDayNote(
        /** The record. */
        val value: DayNote,
    ) : BackupRecord

    /** A journal. */
    public data class OfJournal(
        /** The record. */
        val value: Journal,
    ) : BackupRecord

    /** A journal entry. */
    public data class OfJournalEntry(
        /** The record. */
        val value: JournalEntry,
    ) : BackupRecord

    /** A custom journal prompt. */
    public data class OfPrompt(
        /** The record. */
        val value: JournalPrompt,
    ) : BackupRecord
}
