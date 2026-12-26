package com.habitspen.core.data

import com.habitspen.core.database.GateResult
import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.SnapshotReads
import com.habitspen.core.database.WriteGate
import com.habitspen.core.database.WriteTx
import com.habitspen.core.database.tryReadOnReader
import com.habitspen.core.model.StoredSession
import com.habitspen.core.network.ApiResult
import com.habitspen.core.network.HabitsApi
import com.habitspen.core.syncprotocol.SyncReply
import com.habitspen.core.syncprotocol.SyncRequest
import com.habitspen.core.syncprotocol.SyncRows
import com.habitspen.core.syncprotocol.SyncTable
import com.habitspen.core.syncprotocol.WireRow
import java.time.Clock
import java.time.LocalDate

/** Requests in one round, so that a server that misbehaves can't keep the phone busy for ever. */
internal const val MAX_REQUESTS: Int = 400

/** Rows of a page saved at a time, so that a tick never waits long behind a full page. */
private const val ROWS_PER_TURN = 250

/** What every round works with. */
internal class RoundParts(
    val db: HabitsDb,
    val gate: WriteGate,
    val api: HabitsApi,
    val sessions: Sessions,
    val publishing: Publishing,
    val clock: Clock,
    val newId: () -> String,
)

/** What a request of a round led to. */
internal sealed interface Asked {
    /** The server answered a phone that last spoke to [knownDatabase]. */
    class Answered(val reply: SyncReply, val knownDatabase: String?) : Asked

    /** The round is over. */
    class Ended(val end: RoundEnd) : Asked
}

/** How a round goes on after an answer. */
internal sealed interface Step {
    /** With the next request. */
    data object Next : Step

    /** From the first waiting row again. */
    data object FromTheStart : Step

    /** Not at all; with [end], the whole round is over. */
    class Through(val end: RoundEnd?) : Step
}

/**
 * The reads, requests and writes of one round. Every write first looks whether [session] is still
 * the one in use (04c §4.4), and the network is never waited for inside the gate.
 */
internal class RoundTurns(private val parts: RoundParts, private val session: StoredSession) {
    private val epoch = parts.gate.epoch

    val clock: Clock = parts.clock
    val newId: () -> String = parts.newId

    /** Null when [block] ran and was committed. */
    suspend fun write(writing: Writing, block: WriteTx.() -> Unit): RoundEnd? {
        val result = parts.gate.tryTurn {
            parts.publishing.by(writing) {
                val mine = isCurrent()
                if (mine) block()
                mine
            }
        }
        return when (result) {
            is GateResult.Ok -> if (result.value) null else RoundEnd.Superseded
            is GateResult.Failed -> RoundEnd.Broken
        }
    }

    /** Null when the phone's file couldn't be read. */
    suspend fun <T : Any> read(block: SnapshotReads.() -> T): T? =
        (parts.db.tryReadOnReader(block) as? GateResult.Ok)?.value

    suspend fun ask(changes: SyncRows): Asked {
        var cursor = 0L
        var database: String? = null
        // What goes up was read outside the gate: the phone may have become someone else's meanwhile.
        val end = write(Writing.PART) {
            cursor = meta.get(MetaKey.CURSOR)?.toLongOrNull() ?: 0L
            database = meta.get(MetaKey.DATABASE_ID)
        }
        if (end != null) return Asked.Ended(end)
        val request = SyncRequest(cursor = cursor, changes = changes, today = LocalDate.now(clock).toString())
        return when (val answer = parts.api.sync.sync(session, request)) {
            is ApiResult.Ok -> Asked.Answered(answer.value, database)

            is ApiResult.Failed ->
                Asked.Ended(if (isCurrent()) RoundEnd.Failed(answer.failure) else RoundEnd.Superseded)
        }
    }

    /**
     * Saves the rows of an answer in parts, with [first] before them all. The cursor moves with the
     * last part and [last], so a stop in between only brings the page once more.
     */
    suspend fun save(
        reply: SyncReply,
        writing: Writing,
        take: WriteTx.(WireRow) -> Unit,
        first: WriteTx.() -> Unit = {},
        last: WriteTx.() -> Unit,
    ): RoundEnd? {
        val pages = reply.changes.inOrder().chunked(ROWS_PER_TURN).ifEmpty { listOf(emptyList()) }
        for ((index, page) in pages.withIndex()) {
            val isLast = index == pages.lastIndex
            val end = write(if (isLast) writing else Writing.PART) {
                if (index == 0) first()
                for (row in page) take(row)
                if (isLast) {
                    meta.set(MetaKey.CURSOR, reply.cursor.toString())
                    last()
                }
            }
            if (end != null) return end
        }
        return null
    }

    private fun isCurrent(): Boolean = parts.gate.epoch == epoch && parts.sessions.current == session
}

private fun SyncRows.inOrder(): List<WireRow> = SyncTable.entries.flatMap(::rows)
