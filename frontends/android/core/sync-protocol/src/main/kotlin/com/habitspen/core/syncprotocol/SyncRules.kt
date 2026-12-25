package com.habitspen.core.syncprotocol

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException

private const val PURGED = "purged"
private const val DISCARD = "discard"
private const val QUOTA = "quota"

/** Reasons that mean "what this row belongs to isn't on the server". */
private val PARENT_MISSING = setOf("unknown_habit", "not_found", "journal_deleted")

/** What an answer to a sync request asks of the phone (stage-e-sync.md §4 and §5). */
public enum class ReplyMeaning {
    /** An ordinary answer: save it. */
    CHANGES,

    /** Another database, restored after a loss: send everything again. */
    SEND_ALL_AGAIN,

    /** Another database, taken back in time on purpose: keep only what was never sent. */
    KEEP_UNSENT,

    /** Away for so long that deletions were forgotten: read everything again. */
    READ_ALL_AGAIN,
}

/** What becomes of a row the server refused (stage-e-sync.md §6). */
public sealed interface Refusal {
    /** Whether the person is told. */
    public val told: Boolean

    /** The server's [row] replaces the phone's. */
    public data class Replace(
        /** The server's copy. */
        val row: WireRow,
        override val told: Boolean,
    ) : Refusal

    /** The server has none, so the phone's goes too. */
    public data class Remove(override val told: Boolean) : Refusal

    /** The account is full: the row stays on the phone, unsent (C17). */
    public data object KeepHere : Refusal {
        override val told: Boolean = false
    }
}

/** The pure decisions of a sync round. */
public object SyncRules {

    /** What [reply] asks of a phone that last spoke to the database [knownDatabase]. */
    public fun meaningOf(reply: SyncReply, knownDatabase: String?): ReplyMeaning = when {
        reply.database.id != knownDatabase ->
            if (reply.database.afterRestore == DISCARD) ReplyMeaning.KEEP_UNSENT else ReplyMeaning.SEND_ALL_AGAIN

        reply.restart == PURGED -> ReplyMeaning.READ_ALL_AGAIN

        else -> ReplyMeaning.CHANGES
    }

    /**
     * What becomes of [sent], refused with [rejection]. [parentKeptHere] is true when the habit or
     * journal it belongs to is itself only on this phone because the account is full.
     */
    public fun settle(sent: WireRow, rejection: RejectionWire, parentKeptHere: Boolean): Refusal {
        val waitsForRoom = rejection.reason == QUOTA || (parentKeptHere && rejection.reason in PARENT_MISSING)
        val server = serverRow(tableOf(sent), rejection)
        // A deletion of something the server has already forgotten is what the person wanted.
        val told = !(rejection.reason == PURGED && sent.deleted)
        return when {
            server != null -> Refusal.Replace(row = server, told = told)
            waitsForRoom -> Refusal.KeepHere
            else -> Refusal.Remove(told)
        }
    }

    /** Whether the server's row, changed at [serverAt], replaces the phone's, changed at [phoneAt]. */
    public fun takesServerRow(phoneUnsent: Boolean, phoneAt: Long, serverAt: Long): Boolean =
        !phoneUnsent || serverAt >= phoneAt

    private fun serverRow(table: SyncTable, rejection: RejectionWire): WireRow? = when (table) {
        SyncTable.ROUTINES -> read(CategoryWire.serializer(), rejection)
        SyncTable.GROUPS -> read(GroupWire.serializer(), rejection)
        SyncTable.HABITS -> read(HabitWire.serializer(), rejection)
        SyncTable.ENTRIES -> read(EntryWire.serializer(), rejection)
        SyncTable.DAY_NOTES -> read(DayNoteWire.serializer(), rejection)
        SyncTable.JOURNALS -> read(JournalWire.serializer(), rejection)
        SyncTable.JOURNAL_PROMPTS -> read(PromptWire.serializer(), rejection)
        SyncTable.JOURNAL_ENTRIES -> read(JournalEntryWire.serializer(), rejection)
    }

    /** Fails the round, as any other unreadable part of an answer does, rather than losing the row. */
    @Throws(SerializationException::class)
    private fun <T : WireRow> read(serializer: KSerializer<T>, rejection: RejectionWire): T? =
        rejection.server?.let { WireJson.reading.decodeFromJsonElement(serializer, it) }
}
