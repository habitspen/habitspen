package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.WriteTx
import com.habitspen.core.domain.limits.MAX_SCHEDULE_SEGMENTS
import com.habitspen.core.domain.limits.nextStamp
import com.habitspen.core.domain.scoring.shortenSchedule
import com.habitspen.core.syncprotocol.ReplyMeaning
import com.habitspen.core.syncprotocol.SyncReply
import com.habitspen.core.syncprotocol.SyncRules
import kotlinx.serialization.SerializationException

/**
 * One round of the sync (stage-e-sync.md §4 and §5): sends what changed here, brings what changed
 * there, until both are through.
 */
internal class SyncRound(
    private val turns: RoundTurns,
    private val held: HeldBack,
    private val tell: (RoundNews) -> Unit,
) {
    private val replies = ReplyWrites(held, turns.clock, turns.newId)
    private var isFirstDownload = false
    private var isGuestMove = false
    private var rows = 0
    private var refused = Refused(count = 0, reason = null)
    private var restarts = 0
    private var freshStarts = 0

    suspend fun run(): RoundEnd = try {
        begin() ?: guestFirst() ?: exchange() ?: finish() ?: RoundEnd.Done(refused)
    } catch (_: SerializationException) {
        // A refused row whose copy on the server can't be read; nothing of that part was saved.
        RoundEnd.Broken
    }

    /** Null to go on, as for all that follow. */
    private suspend fun begin(): RoundEnd? = turns.write(Writing.SYNC) {
        isFirstDownload = meta.get(MetaKey.INITIAL_SYNC) != null || meta.get(MetaKey.DATABASE_ID) == null
        isGuestMove = meta.get(MetaKey.GUEST_MOVE) != null
        if (isFirstDownload) meta.set(MetaKey.INITIAL_SYNC, META_TRUE_ONE)
        held.setTooLong(shortenLongSchedules())
    }

    private suspend fun guestFirst(): RoundEnd? {
        if (!isGuestMove) return null
        val download = GuestDownload(turns, replies) { show(isDownloading = true, rows = it) }
        return download.run().also { rows = download.rows }
    }

    private suspend fun exchange(): RoundEnd? {
        var reader = UploadReader(held)
        repeat(MAX_REQUESTS) {
            val upload = turns.read { reader.next(this) } ?: return RoundEnd.Broken
            show(isDownloading = upload.rows.count == 0, rows = rows)
            val step = when (val answer = turns.ask(upload.rows)) {
                is Asked.Ended -> Step.Through(answer.end)
                is Asked.Answered -> take(answer, upload)
            }
            when (step) {
                Step.Next -> Unit
                Step.FromTheStart -> reader = UploadReader(held)
                is Step.Through -> return step.end
            }
        }
        // The next round goes on from here.
        return null
    }

    private suspend fun take(answer: Asked.Answered, upload: Upload): Step {
        val reply = answer.reply
        val meaning = SyncRules.meaningOf(reply, answer.knownDatabase)
        val end = if (meaning == ReplyMeaning.CHANGES) save(upload, reply) else startOver(meaning, reply)
        return when {
            end != null -> Step.Through(end)
            replies.refusedFreshId -> Step.Through(RoundEnd.Broken)
            meaning != ReplyMeaning.CHANGES || held.takeRoomMade() || replies.needsRescan -> Step.FromTheStart
            upload.isLast && !reply.more -> Step.Through(null)
            else -> Step.Next
        }
    }

    private suspend fun startOver(meaning: ReplyMeaning, reply: SyncReply): RoundEnd? {
        val times = if (meaning == ReplyMeaning.READ_ALL_AGAIN) ++freshStarts else ++restarts
        if (times > 1) return RoundEnd.Broken
        return turns.write(Writing.SYNC) {
            when (meaning) {
                ReplyMeaning.SEND_ALL_AGAIN -> sync.resendEverything()
                ReplyMeaning.KEEP_UNSENT -> sync.dropConfirmed()
                ReplyMeaning.READ_ALL_AGAIN -> sync.startFresh()
                ReplyMeaning.CHANGES -> Unit
            }
            meta.remove(MetaKey.CURSOR)
            if (meaning == ReplyMeaning.READ_ALL_AGAIN) {
                meta.set(MetaKey.FRESH_START, META_TRUE_ONE)
            } else {
                meta.set(MetaKey.DATABASE_ID, reply.database.id)
                meta.remove(MetaKey.FRESH_START)
            }
        }
    }

    private suspend fun save(upload: Upload, reply: SyncReply): RoundEnd? {
        val end = turns.save(
            reply = reply,
            writing = if (isFirstDownload) Writing.DOWNLOAD else Writing.SYNC,
            take = { replies.take(this, it) },
            first = { count(replies.confirm(tx = this, sent = upload.rows, rejected = reply.rejected)) },
        ) {
            if (!reply.more && meta.get(MetaKey.FRESH_START) != null) {
                sync.finishFresh()
                meta.remove(MetaKey.FRESH_START)
            }
        }
        rows += reply.changes.count
        return end
    }

    private fun count(more: Refused) {
        refused = Refused(count = refused.count + more.count, reason = refused.reason ?: more.reason)
    }

    // It also shows what the last pages of a first download left waiting.
    private suspend fun finish(): RoundEnd? = turns.write(Writing.SYNC) { meta.remove(MetaKey.INITIAL_SYNC) }

    private fun show(isDownloading: Boolean, rows: Int) {
        tell(RoundNews(firstDownload = isFirstDownload, downloading = isDownloading, rows = rows))
    }

    /**
     * Shortens the days of habits with more parts than the server takes, where that changes no day
     * (03b §2.3). Answers those that can't be shortened, by ID and name: they stay on the phone.
     */
    private fun WriteTx.shortenLongSchedules(): Map<String, String> {
        val tooLong = LinkedHashMap<String, String>()
        for (habit in reads.habits().items.filter { it.schedule.size > MAX_SCHEDULE_SEGMENTS }) {
            val shorter = shortenSchedule(habit.schedule, habit.startDate)
            if (shorter == null) {
                tooLong[habit.id.value] = habit.name
            } else {
                val stamp = nextStamp(nowMs = turns.clock.millis(), previous = habit.updatedAt)
                habits.put(habit = habit.copy(schedule = shorter, updatedAt = stamp), dirty = true)
            }
        }
        return tooLong
    }
}
