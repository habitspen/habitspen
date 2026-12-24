package com.habitspen.core.database

import com.habitspen.core.model.HabitId
import java.time.LocalDate

/**
 * Composite key identifying one entry cell in [ChangeSet] (04 §8.2).
 */
public data class EntryKey(
    /** Habit whose log cell changed. */
    val habitId: HabitId,
    /** Calendar day of the changed log cell. */
    val day: LocalDate,
)

/**
 * Summary of what actually changed on disk during one write turn or exclusive turn (04 §8.2).
 *
 * Rows whose upsert reported `SELECT changes() = 0` and bookkeeping [MetaKey] writes never enter
 * a [ChangeSet], so quiet sync rounds produce [EMPTY] and publish no new snapshot.
 */
public data class ChangeSet(
    /** Entries whose live value changed (added, edited, or deleted). */
    val valueChanges: Set<EntryKey> = emptySet(),
    /** Entries whose note changed while their live value stayed identical. */
    val noteOnlyChanges: Set<EntryKey> = emptySet(),
    /** Includes text changes made alongside a new value in the same turn. */
    val entryNotesChanged: Boolean = false,
    /** True when any habit row changed. */
    val habitsChanged: Boolean = false,
    /** True when any routine (`categories`) row changed. */
    val routinesChanged: Boolean = false,
    /** True when any Group row changed. */
    val groupsChanged: Boolean = false,
    /** True when any journal row changed. */
    val journalsChanged: Boolean = false,
    /** True when any custom prompt row changed. */
    val promptsChanged: Boolean = false,
    /** True when any day-note row changed. */
    val dayNotesChanged: Boolean = false,
    /** True when any journal entry row changed. */
    val journalEntriesChanged: Boolean = false,
    /** Observable [MetaKey]s whose stored value actually changed. */
    val metaChanges: Set<MetaKey> = emptySet(),
    /** True when a full reload is required (open, wipe, restore, account switch). */
    val reload: Boolean = false,
) {
    /** True when nothing observable changed. */
    public val isEmpty: Boolean
        get() = !reload &&
            valueChanges.isEmpty() &&
            noteOnlyChanges.isEmpty() &&
            !entryNotesChanged &&
            !habitsChanged &&
            !routinesChanged &&
            !groupsChanged &&
            !journalsChanged &&
            !promptsChanged &&
            !dayNotesChanged &&
            !journalEntriesChanged &&
            metaChanges.isEmpty()

    /** Merges [other] into this change set, keeping value changes ahead of note-only changes. */
    public fun plus(other: ChangeSet): ChangeSet {
        if (other.isEmpty) return this
        if (isEmpty) return other
        val mergedValues = valueChanges + other.valueChanges
        val mergedNotes = (noteOnlyChanges + other.noteOnlyChanges) - mergedValues
        return ChangeSet(
            valueChanges = mergedValues,
            noteOnlyChanges = mergedNotes,
            entryNotesChanged = entryNotesChanged || other.entryNotesChanged,
            habitsChanged = habitsChanged || other.habitsChanged,
            routinesChanged = routinesChanged || other.routinesChanged,
            groupsChanged = groupsChanged || other.groupsChanged,
            journalsChanged = journalsChanged || other.journalsChanged,
            promptsChanged = promptsChanged || other.promptsChanged,
            dayNotesChanged = dayNotesChanged || other.dayNotesChanged,
            journalEntriesChanged = journalEntriesChanged || other.journalEntriesChanged,
            metaChanges = metaChanges + other.metaChanges,
            reload = reload || other.reload,
        )
    }

    /** Constants for [ChangeSet]. */
    public companion object {
        /** Empty change set indicating nothing observable changed. */
        public val EMPTY: ChangeSet = ChangeSet()

        /** Change set requesting a full snapshot reload. */
        public val RELOAD: ChangeSet = ChangeSet(reload = true)
    }
}

/**
 * Snapshot read result carrying both valid records and the count of skipped invalid rows (04 §4).
 */
public data class LoadedRows<T>(
    /** Valid live records in query order. */
    val items: List<T>,
    /** Number of non-deleted rows skipped because a required date field was invalid. */
    val skippedRows: Int = 0,
)

// [keepsKeys] is false for the stage: nothing observes it, and a key for every row of a file
// would be kept until the last one.
internal class ChangeSetBuilder(private val keepsKeys: Boolean = true) {
    private val valueChanges = LinkedHashSet<EntryKey>()
    private val noteOnlyChanges = LinkedHashSet<EntryKey>()
    private val metaChanges = LinkedHashSet<MetaKey>()
    var entryNotesChanged: Boolean = false
    private var habitsChanged = false
    private var routinesChanged = false
    private var groupsChanged = false
    private var journalsChanged = false
    private var promptsChanged = false
    private var dayNotesChanged = false
    private var journalEntriesChanged = false
    private var reload = false

    fun recordValueChange(key: EntryKey) {
        if (!keepsKeys) return
        valueChanges.add(key)
        noteOnlyChanges.remove(key)
    }

    fun recordNoteOnlyChange(key: EntryKey) {
        if (keepsKeys && key !in valueChanges) {
            noteOnlyChanges.add(key)
        }
    }

    fun markHabitsChanged() {
        habitsChanged = true
    }

    fun markRoutinesChanged() {
        routinesChanged = true
    }

    fun markGroupsChanged() {
        groupsChanged = true
    }

    fun markJournalsChanged() {
        journalsChanged = true
    }

    fun markPromptsChanged() {
        promptsChanged = true
    }

    fun markDayNotesChanged() {
        dayNotesChanged = true
    }

    fun markJournalEntriesChanged() {
        journalEntriesChanged = true
    }

    fun recordMetaChange(key: MetaKey) {
        if (key.observable) {
            metaChanges.add(key)
        }
    }

    fun markReload() {
        reload = true
    }

    fun build(): ChangeSet = ChangeSet(
        valueChanges = valueChanges.toSet(),
        noteOnlyChanges = noteOnlyChanges.toSet(),
        entryNotesChanged = entryNotesChanged,
        habitsChanged = habitsChanged,
        routinesChanged = routinesChanged,
        groupsChanged = groupsChanged,
        journalsChanged = journalsChanged,
        promptsChanged = promptsChanged,
        dayNotesChanged = dayNotesChanged,
        journalEntriesChanged = journalEntriesChanged,
        metaChanges = metaChanges.toSet(),
        reload = reload,
    )
}
