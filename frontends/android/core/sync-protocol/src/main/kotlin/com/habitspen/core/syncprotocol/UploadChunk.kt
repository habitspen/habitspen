package com.habitspen.core.syncprotocol

import kotlinx.serialization.KSerializer

/** Rows in one upload; the server takes no more. */
public const val MAX_UPLOAD_ROWS: Int = 500

/** Bytes in one upload, so that one lost on a weak connection is soon sent again. */
public const val MAX_UPLOAD_BYTES: Int = 512 * 1024

private const val COMMA = 1

/**
 * Gathers the rows of one upload until it is full (stage-e-sync.md §4). Rows come in the order of
 * [SyncTable]; a row that is bigger than a whole upload goes alone.
 */
public class UploadChunk {
    private val rows = SyncTable.entries.associateWith { ArrayList<WireRow>() }
    private var bytes = 0

    /** How many rows it holds. */
    public var count: Int = 0
        private set

    /** True when not one more row goes in, whatever its size. */
    public val isFull: Boolean
        get() = count >= MAX_UPLOAD_ROWS || bytes >= MAX_UPLOAD_BYTES

    /** Adds [row], or answers false when it has to wait for the next upload. */
    public fun add(row: WireRow): Boolean {
        if (count >= MAX_UPLOAD_ROWS) return false
        val size = sizeOf(row) + COMMA
        if (count > 0 && bytes + size > MAX_UPLOAD_BYTES) return false
        rows.getValue(tableOf(row)).add(row)
        bytes += size
        count++
        return true
    }

    /** What was gathered. */
    public fun toRows(): SyncRows = SyncRows(
        routines = rows.getValue(SyncTable.ROUTINES).filterIsInstance<CategoryWire>(),
        groups = rows.getValue(SyncTable.GROUPS).filterIsInstance<GroupWire>(),
        habits = rows.getValue(SyncTable.HABITS).filterIsInstance<HabitWire>(),
        entries = rows.getValue(SyncTable.ENTRIES).filterIsInstance<EntryWire>(),
        dayNotes = rows.getValue(SyncTable.DAY_NOTES).filterIsInstance<DayNoteWire>(),
        journals = rows.getValue(SyncTable.JOURNALS).filterIsInstance<JournalWire>(),
        journalPrompts = rows.getValue(SyncTable.JOURNAL_PROMPTS).filterIsInstance<PromptWire>(),
        journalEntries = rows.getValue(SyncTable.JOURNAL_ENTRIES).filterIsInstance<JournalEntryWire>(),
    )
}

/** The table [row] belongs to. */
public fun tableOf(row: WireRow): SyncTable = when (row) {
    is CategoryWire -> SyncTable.ROUTINES
    is GroupWire -> SyncTable.GROUPS
    is HabitWire -> SyncTable.HABITS
    is EntryWire -> SyncTable.ENTRIES
    is DayNoteWire -> SyncTable.DAY_NOTES
    is JournalWire -> SyncTable.JOURNALS
    is PromptWire -> SyncTable.JOURNAL_PROMPTS
    is JournalEntryWire -> SyncTable.JOURNAL_ENTRIES
}

private fun sizeOf(row: WireRow): Int = when (row) {
    is CategoryWire -> sizeAs(CategoryWire.serializer(), row)
    is GroupWire -> sizeAs(GroupWire.serializer(), row)
    is HabitWire -> sizeAs(HabitWire.serializer(), row)
    is EntryWire -> sizeAs(EntryWire.serializer(), row)
    is DayNoteWire -> sizeAs(DayNoteWire.serializer(), row)
    is JournalWire -> sizeAs(JournalWire.serializer(), row)
    is PromptWire -> sizeAs(PromptWire.serializer(), row)
    is JournalEntryWire -> sizeAs(JournalEntryWire.serializer(), row)
}

private fun <T> sizeAs(serializer: KSerializer<T>, row: T): Int =
    WireJson.writing.encodeToString(serializer, row).encodeToByteArray().size
