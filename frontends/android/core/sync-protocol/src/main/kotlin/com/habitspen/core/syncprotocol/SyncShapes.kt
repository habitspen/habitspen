package com.habitspen.core.syncprotocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Rows of the eight synced tables, in the order both sides handle them. */
@Serializable
public data class SyncRows(
    /** Routines. */
    @SerialName("categories") val routines: List<CategoryWire> = emptyList(),
    /** Groups; servers before the Groups update leave them out. */
    val groups: List<GroupWire> = emptyList(),
    /** Habits. */
    val habits: List<HabitWire> = emptyList(),
    /** What was logged. */
    val entries: List<EntryWire> = emptyList(),
    /** Notes of days. */
    @SerialName("day_notes") val dayNotes: List<DayNoteWire> = emptyList(),
    /** Journals. */
    val journals: List<JournalWire> = emptyList(),
    /** The person's own prompts. */
    @SerialName("journal_prompts") val journalPrompts: List<PromptWire> = emptyList(),
    /** Journal entries. */
    @SerialName("journal_entries") val journalEntries: List<JournalEntryWire> = emptyList(),
) {
    /** How many rows there are in all. */
    public val count: Int
        get() = SyncTable.entries.sumOf { rows(it).size }

    /** The rows of [table]. */
    public fun rows(table: SyncTable): List<WireRow> = when (table) {
        SyncTable.ROUTINES -> routines
        SyncTable.GROUPS -> groups
        SyncTable.HABITS -> habits
        SyncTable.ENTRIES -> entries
        SyncTable.DAY_NOTES -> dayNotes
        SyncTable.JOURNALS -> journals
        SyncTable.JOURNAL_PROMPTS -> journalPrompts
        SyncTable.JOURNAL_ENTRIES -> journalEntries
    }
}

/** The synced tables, in the order of an upload: what others refer to goes first. */
public enum class SyncTable(
    /** Its name on the wire and in the database. */
    public val wire: String,
) {
    /** Routines. */
    ROUTINES("categories"),

    /** Groups. */
    GROUPS("groups"),

    /** Habits. */
    HABITS("habits"),

    /** What was logged. */
    ENTRIES("entries"),

    /** Notes of days. */
    DAY_NOTES("day_notes"),

    /** Journals. */
    JOURNALS("journals"),

    /** The person's own prompts. */
    JOURNAL_PROMPTS("journal_prompts"),

    /** Journal entries. */
    JOURNAL_ENTRIES("journal_entries"),
    ;

    /** Finding a table by name. */
    public companion object {
        /** The table called [wire], or null for one this version doesn't know. */
        public fun of(wire: String): SyncTable? = entries.firstOrNull { it.wire == wire }
    }
}

/** What `POST /sync` is sent. */
@Serializable
public data class SyncRequest(
    /** How far this phone has read, 0 for from the start. */
    val cursor: Long,
    /** What changed here. */
    val changes: SyncRows,
    /** Today where the phone is, `YYYY-MM-DD`. */
    val today: String,
)

/** What `POST /sync` answers. */
@Serializable
public data class SyncReply(
    /** How far this answer reads. */
    val cursor: Long,
    /** True when there is more to read. */
    val more: Boolean = false,
    /** Which database answered. */
    val database: DatabaseWire,
    /** `purged` when this phone was away for too long. */
    val restart: String? = null,
    /** What changed on the server. */
    val changes: SyncRows = SyncRows(),
    /** Rows of the request that weren't saved. */
    val rejected: List<RejectionWire> = emptyList(),
)

/** The server's database: its ID changes when it was restored from a backup. */
@Serializable
public data class DatabaseWire(
    /** Its ID. */
    val id: String,
    /** `resend` or `discard`. */
    @SerialName("after_restore") val afterRestore: String = "resend",
)

/** A row the server didn't save. */
@Serializable
public data class RejectionWire(
    /** The table's name. */
    val table: String,
    /** Its place in the list that was sent. */
    val index: Int,
    /** A short reason, for the app. */
    val reason: String = "",
    /** The reason in words. */
    val message: String = "",
    /** The server's copy, if it has one. */
    val server: JsonObject? = null,
)
