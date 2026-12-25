package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.WriteTx
import com.habitspen.core.model.parseWireDay
import com.habitspen.core.model.takeCodePoints
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.syncprotocol.DayNoteWire
import com.habitspen.core.syncprotocol.SyncReply
import com.habitspen.core.syncprotocol.SyncRows
import com.habitspen.core.syncprotocol.WireRow

/** The longest day note the server keeps, in whole characters. */
private const val MAX_DAY_NOTE = 5_000

/**
 * The first part of the first round after a guest logged in: it brings the whole account before
 * anything is sent (stage-e-sync.md §7). Sent first, the guest's journal entries would name a
 * journal the account may not have.
 */
internal class GuestDownload(
    private val turns: RoundTurns,
    private val replies: ReplyWrites,
    private val tell: (rows: Int) -> Unit,
) {
    private val clock = turns.clock
    private var hasStartedOver = false

    /** How many rows came. */
    var rows = 0
        private set

    /** Null to go on with the round. */
    suspend fun run(): RoundEnd? {
        repeat(MAX_REQUESTS) {
            tell(rows)
            val step = when (val answer = turns.ask(SyncRows())) {
                is Asked.Ended -> Step.Through(answer.end)
                is Asked.Answered -> take(answer)
            }
            if (step is Step.Through) return step.end
        }
        // More than any account holds; the next round goes on from here.
        return RoundEnd.Done(Refused(count = 0, reason = null))
    }

    private suspend fun take(answer: Asked.Answered): Step {
        val reply = answer.reply
        val isSameServer = reply.database.id == answer.knownDatabase && reply.restart == null
        if (!isSameServer && hasStartedOver) return Step.Through(RoundEnd.Broken)
        val end = if (isSameServer) {
            rows += reply.changes.count
            turns.save(reply, Writing.DOWNLOAD, take = { join(this, it) }) { lastOf(reply) }
        } else {
            hasStartedOver = true
            turns.write(Writing.SYNC) { startAt(reply.database.id) }
        }
        val isThrough = end != null || (isSameServer && !reply.more)
        return if (isThrough) Step.Through(end) else Step.Next
    }

    private fun WriteTx.startAt(database: String) {
        meta.set(MetaKey.DATABASE_ID, database)
        meta.remove(MetaKey.CURSOR)
    }

    private fun WriteTx.lastOf(reply: SyncReply) {
        if (reply.more) return
        val now = clock.millis()
        guestMove.adoptAccountMainJournal(now)
        guestMove.joinSameNamedGroups(now)
        meta.remove(MetaKey.GUEST_MOVE)
    }

    /** A day with a note on both sides keeps both, the account's first. */
    private fun join(tx: WriteTx, row: WireRow) {
        val note = row as? DayNoteWire
        val joined = note?.let { joinedNote(tx, it) }
        when {
            joined == null -> replies.take(tx, row)

            // The account's says all of the phone's already, so nothing has to go up.
            joined == note.note -> tx.putServerRow(note)

            else -> {
                val stamp = maxOf(a = note.updatedAt + 1, b = clock.millis())
                tx.dayNotes.put(row = note.copy(note = joined, updatedAt = stamp).toRow(), dirty = true, known = true)
            }
        }
    }

    /** Null when there is nothing of the guest's to keep on that day. */
    private fun joinedNote(tx: WriteTx, account: DayNoteWire): String? {
        val here = tx.sync.stateOf(account.key())
        // `known`: the two were joined already, and the page came once more after a stop.
        if (here == null || !here.unsent || here.known || account.deleted) return null
        val theirs = account.note.trimWhiteSpace()
        val own = tx.noteOn(account.day).trimWhiteSpace()
        return when {
            theirs.isEmpty() || own.isEmpty() -> null
            theirs.contains(own) -> account.note
            else -> "$theirs\n\n$own".takeCodePoints(MAX_DAY_NOTE)
        }
    }
}

private fun WriteTx.noteOn(day: String): String {
    val stored = parseWireDay(day)?.let { dayNotes.findRow(it) }
    return if (stored == null || stored.deleted) "" else stored.note
}
