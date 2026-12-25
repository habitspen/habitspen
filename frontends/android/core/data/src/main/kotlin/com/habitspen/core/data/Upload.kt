package com.habitspen.core.data

import com.habitspen.core.database.SnapshotReads
import com.habitspen.core.database.UnsentReads
import com.habitspen.core.database.UnsentRow
import com.habitspen.core.database.unsent
import com.habitspen.core.syncprotocol.SyncRows
import com.habitspen.core.syncprotocol.UploadChunk
import com.habitspen.core.syncprotocol.WireRow

/** One upload of a round. */
internal class Upload(
    val rows: SyncRows,
    /** True when nothing is left to send after this one. */
    val isLast: Boolean,
)

/**
 * Cuts what waits to go up into uploads, reading only as much as goes into the next one. The two big
 * tables are read through once; of the others, what an answer confirmed is no longer there.
 */
internal class UploadReader(private val held: HeldBack) {
    private var logsRead = 0L
    private var entriesRead = 0L

    fun next(reads: SnapshotReads): Upload {
        val chunk = UploadChunk()
        val unsent = reads.unsent
        val everything = small(chunk, unsent) &&
            fill(chunk, { unsent.entries(logsRead, it) }, { it.toEntryWire() }) { logsRead = it } &&
            fill(chunk, unsent::dayNotes, { it.toDayNoteWire() }) &&
            fill(chunk, unsent::journals, { it.toJournalWire() }) &&
            fill(chunk, unsent::prompts, { it.toPromptWire() }) &&
            fill(chunk, { unsent.journalEntries(entriesRead, it) }, { it.toJournalEntryWire() }) { entriesRead = it }
        return Upload(rows = chunk.toRows(), isLast = everything)
    }

    private fun small(chunk: UploadChunk, unsent: UnsentReads): Boolean =
        fill(chunk, unsent::routines, { it.toRoutineWire() }) &&
            fill(chunk, unsent::groups, { it.toGroupWire() }) &&
            fill(chunk, unsent::habits, { it.toHabitWire() })

    /** False when a row had to stay for the next upload. */
    private fun <T> fill(
        chunk: UploadChunk,
        rows: ((UnsentRow<T>) -> Boolean) -> Unit,
        toWire: (UnsentRow<T>) -> WireRow,
        onRead: (place: Long) -> Unit = {},
    ): Boolean {
        var fits = true
        rows { unsent ->
            val row = toWire(unsent)
            fits = held.holds(row) || chunk.add(row)
            if (fits) onRead(unsent.place)
            fits
        }
        return fits
    }
}
