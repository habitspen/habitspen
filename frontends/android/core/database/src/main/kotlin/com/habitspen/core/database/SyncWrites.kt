package com.habitspen.core.database

import androidx.sqlite.SQLiteStatement
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.parseWireDay

private const val STATE_UPDATED_AT = 0
private const val STATE_DIRTY = 1
private const val STATE_KNOWN = 2

/** The eight tables an account syncs, in the order both sides handle them. */
public enum class SyncedTable {
    /** `categories`. */
    ROUTINES,

    /** `groups`. */
    GROUPS,

    /** `habits`. */
    HABITS,

    /** `entries`. */
    ENTRIES,

    /** `day_notes`. */
    DAY_NOTES,

    /** `journals`. */
    JOURNALS,

    /** `journal_prompts`. */
    PROMPTS,

    /** `journal_entries`. */
    JOURNAL_ENTRIES,
}

/** Which row of which table. */
public data class SyncKey(
    /** The table. */
    val table: SyncedTable,
    /** Its ID; a habit's for a log, the day for a day note. */
    val id: String,
    /** The day of a log, null elsewhere. */
    val day: String? = null,
)

/** What a stored row is to the sync. */
public data class SyncState(
    /** When it was last changed. */
    val updatedAt: Long,
    /** True while it waits to go up. */
    val unsent: Boolean,
    /** True once the server had it. */
    val known: Boolean,
)

/** What only a sync does to the tables, reachable only through [WriteTx] (stage-e-sync.md §4 and §5). */
public class SyncWriter internal constructor(
    private val cache: StatementCache,
    private val changes: ChangeSetBuilder,
    private val onStatement: () -> Unit,
) {
    /** What the row of [key] is to the sync, or null when the phone has none. */
    public fun stateOf(key: SyncKey): SyncState? {
        val statement = SyncStateSql.all[key.table.ordinal]
        return cache.use(key = statement.key, prepare = statement.make) { stmt ->
            stmt.bindKey(key)
            if (!stmt.step()) return@use null
            SyncState(
                updatedAt = stmt.getLong(STATE_UPDATED_AT),
                unsent = stmt.getInt(STATE_DIRTY) == 1,
                known = stmt.getInt(STATE_KNOWN) > 0,
            )
        }
    }

    /**
     * The server has the row as it was at [sentAt]. Bookkeeping: no screen shows it, so it
     * publishes nothing.
     */
    public fun confirm(key: SyncKey, sentAt: Long) {
        change(ConfirmSql.all[key.table.ordinal], key, sentAt)
    }

    /** Removes the row of [key], unless it was changed again since [sentAt]. Answers whether it went. */
    public fun removeSent(key: SyncKey, sentAt: Long): Boolean {
        val removed = change(RemoveSentSql.all[key.table.ordinal], key, sentAt) > 0
        if (removed) markRemoved(key)
        return removed
    }

    /** Changes an unsent copy's ID and its links atomically. A known or deleted row stays put. */
    public fun changeCopyId(key: SyncKey, newId: String): Boolean {
        val statements = CopyIdSql.byTable[key.table] ?: return false
        for ((index, statement) in statements.withIndex()) {
            onStatement()
            cache.use(key = statement.key, prepare = statement.make) { stmt ->
                stmt.bindText(1, newId)
                stmt.bindText(2, key.id)
                stmt.step()
            }
            if (index == 0 && cache.changes() == 0) return false
        }
        if (key.table == SyncedTable.JOURNAL_ENTRIES) changes.markJournalEntriesChanged() else changes.markReload()
        return true
    }

    /** Everything on the phone waits to go up again, as new: the server lost some of it. */
    public fun resendEverything() {
        runAll(ResendSql.all)
    }

    /** Keeps only what was never sent, as new: the server was taken back in time on purpose. */
    public fun dropConfirmed() {
        runAll(DropCleanSql.all)
        runAll(ResendSql.all)
        changes.markReload()
    }

    /** What the server had confirmed stays visible and is in doubt until it is downloaded again. */
    public fun startFresh() {
        runAll(DoubtSql.all)
    }

    /** After the last page: what didn't come back was deleted elsewhere. */
    public fun finishFresh() {
        var removed = 0
        for (statement in DropDoubtfulSql.all) removed += run(statement)
        if (removed > 0) changes.markReload()
    }

    internal fun runAll(statements: List<Prepared>) {
        for (statement in statements) run(statement)
    }

    private fun run(statement: Prepared): Int {
        onStatement()
        cache.exec(statement.key, statement.make)
        return cache.changes()
    }

    private fun change(statement: Prepared, key: SyncKey, sentAt: Long): Int {
        onStatement()
        cache.use(key = statement.key, prepare = statement.make) { stmt ->
            val next = stmt.bindKey(key)
            stmt.bindLong(next, sentAt)
            stmt.step()
        }
        return cache.changes()
    }

    private fun markRemoved(key: SyncKey) {
        when (key.table) {
            SyncedTable.ROUTINES -> changes.markRoutinesChanged()
            SyncedTable.GROUPS -> changes.markGroupsChanged()
            SyncedTable.HABITS -> changes.markHabitsChanged()
            SyncedTable.ENTRIES -> markEntryRemoved(key)
            SyncedTable.DAY_NOTES -> changes.markDayNotesChanged()
            SyncedTable.JOURNALS -> changes.markJournalsChanged()
            SyncedTable.PROMPTS -> changes.markPromptsChanged()
            SyncedTable.JOURNAL_ENTRIES -> changes.markJournalEntriesChanged()
        }
    }

    private fun markEntryRemoved(key: SyncKey) {
        val day = parseWireDay(key.day)
        if (day == null) {
            changes.markReload()
            return
        }
        changes.recordValueChange(EntryKey(habitId = HabitId(key.id), day = day))
        changes.entryNotesChanged = true
    }
}

/** Binds what names the row, and answers the place of the next parameter. */
private fun SQLiteStatement.bindKey(key: SyncKey): Int {
    bindText(1, key.id)
    val day = key.day ?: return 2
    bindText(2, day)
    return AFTER_ID_AND_DAY
}

private const val AFTER_ID_AND_DAY = 3
