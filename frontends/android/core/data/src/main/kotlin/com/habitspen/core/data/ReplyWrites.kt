package com.habitspen.core.data

import com.habitspen.core.database.SyncKey
import com.habitspen.core.database.SyncedTable
import com.habitspen.core.database.WriteTx
import com.habitspen.core.domain.limits.nextStamp
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.syncprotocol.CategoryWire
import com.habitspen.core.syncprotocol.DayNoteWire
import com.habitspen.core.syncprotocol.EntryWire
import com.habitspen.core.syncprotocol.GroupWire
import com.habitspen.core.syncprotocol.HabitWire
import com.habitspen.core.syncprotocol.JournalEntryWire
import com.habitspen.core.syncprotocol.JournalWire
import com.habitspen.core.syncprotocol.PromptWire
import com.habitspen.core.syncprotocol.Refusal
import com.habitspen.core.syncprotocol.RejectionWire
import com.habitspen.core.syncprotocol.SyncRows
import com.habitspen.core.syncprotocol.SyncRules
import com.habitspen.core.syncprotocol.SyncTable
import com.habitspen.core.syncprotocol.WireRow
import java.time.Clock

/** Changes the server refused and the person is told about. */
internal class Refused(val count: Int, val reason: String?)

/** Writes what an answer says about the rows that were sent (stage-e-sync.md §4 and §6). */
internal class ReplyWrites(private val held: HeldBack, private val clock: Clock, private val newId: () -> String) {
    private val assigned = mutableSetOf<SyncKey>()
    private val changed = mutableSetOf<SyncKey>()

    /** A log or journal entry already passed by the upload reader may need sending again. */
    val needsRescan: Boolean get() = changed.isNotEmpty()

    /** Stop rather than repeatedly renaming a row if a server refuses even the fresh ID. */
    var refusedFreshId: Boolean = false
        private set

    /** Confirms every row of [sent] but those in [rejected], which are settled one by one. */
    fun confirm(tx: WriteTx, sent: SyncRows, rejected: List<RejectionWire>): Refused {
        changed.clear()
        val refusals = rejected.associateBy { it.table to it.index }
        val told = LinkedHashSet<RejectionWire>()
        for (table in SyncTable.entries) {
            sent.rows(table).forEachIndexed { index, row ->
                val rejection = refusals[table.wire to index]
                if (rejection == null) {
                    accept(tx, row)
                } else if (settle(tx, row, rejection)) {
                    told.add(rejection)
                }
            }
        }
        for (row in sent.habits + sent.journalEntries) keepLinks(tx, row)
        // The first reason in the order the server gave them.
        return Refused(count = told.size, reason = rejected.firstOrNull { it in told }?.message)
    }

    /** Stores what changed on the server, but never over a newer change that still waits here. */
    fun take(tx: WriteTx, row: WireRow) {
        val here = tx.sync.stateOf(row.key())
        val taken = here == null || SyncRules.takesServerRow(
            phoneUnsent = here.unsent,
            phoneAt = here.updatedAt,
            serverAt = row.updatedAt,
        )
        if (taken) tx.putServerRow(row)
    }

    private fun accept(tx: WriteTx, row: WireRow) {
        val key = row.key()
        tx.sync.confirm(key, row.updatedAt)
        held.taken(key, row.deleted)
    }

    /** Answers whether the person is told. */
    private fun settle(tx: WriteTx, row: WireRow, rejection: RejectionWire): Boolean {
        if (retryCopy(tx, row, rejection)) return false
        val refusal = SyncRules.settle(row, rejection, parentKeptHere = held.belongsToHeld(row))
        val key = row.key()
        if (refusal == Refusal.KeepHere) {
            if (!held.belongsToHeld(row)) held.hold(key)
            return false
        }
        // One changed again since it was sent is left alone: the newer change goes up next time.
        val asSent = tx.sync.stateOf(key)?.updatedAt == row.updatedAt
        when (refusal) {
            is Refusal.Replace -> if (asSent) tx.putServerRow(refusal.row)

            is Refusal.Remove -> if (asSent) {
                if (key.table == SyncedTable.HABITS) forgetHabit(tx, HabitId(key.id))
                tx.sync.removeSent(key, row.updatedAt)
            }

            Refusal.KeepHere -> Unit
        }
        return refusal.told
    }

    /**
     * A restored backup can name records already held by a different account. Only new IDs refused
     * without a server copy are candidates. Parents precede children in confirm(), so a refused log
     * or an entry whose journal just moved is already safe under its new parent.
     */
    private fun retryCopy(tx: WriteTx, row: WireRow, rejection: RejectionWire): Boolean {
        if (rejection.server != null || row.deleted) return false
        if (row is EntryWire) return SyncKey(SyncedTable.HABITS, row.habitId) in changed
        if (row is JournalEntryWire && rejection.reason == "journal_deleted") {
            return row.journalId?.let { SyncKey(SyncedTable.JOURNALS, it) in changed } == true
        }
        if (row.known || rejection.reason != "not_found" || row is DayNoteWire) return false
        val key = row.key()
        if (key in assigned) {
            refusedFreshId = true
        } else {
            val id = newId()
            if (tx.sync.changeCopyId(key, id)) {
                changed.add(key)
                assigned.add(key.copy(id = id))
            }
        }
        return true
    }

    /** What was logged goes with the habit, and journal entries let go of it. */
    private fun forgetHabit(tx: WriteTx, habit: HabitId) {
        tx.entries.deleteLog(habit)
        for (entry in tx.journalEntries.linkedTo(habit)) {
            val stamp = nextStamp(nowMs = clock.millis(), previous = entry.updatedAt)
            tx.journalEntries.put(row = entry.copy(habitId = null, updatedAt = stamp), dirty = true)
        }
    }

    /**
     * What names a Routine, Group or habit the server has no room for was saved there without the
     * link, and comes back so. The phone keeps its own, and sends it again with the other.
     */
    private fun keepLinks(tx: WriteTx, row: WireRow) {
        val here = tx.sync.stateOf(row.key()) ?: return
        if (here.unsent || !held.holds(row)) return
        val stamp = nextStamp(nowMs = clock.millis(), previous = here.updatedAt)
        when (row) {
            is HabitWire -> tx.habits.findRow(HabitId(row.id))?.let {
                tx.habits.put(row = it.copy(updatedAt = stamp), dirty = true)
            }

            is JournalEntryWire -> tx.journalEntries.find(JournalEntryId(row.id))?.let {
                tx.journalEntries.put(row = it.copy(updatedAt = stamp), dirty = true)
            }

            is CategoryWire, is DayNoteWire, is EntryWire, is GroupWire, is JournalWire, is PromptWire -> Unit
        }
    }
}
