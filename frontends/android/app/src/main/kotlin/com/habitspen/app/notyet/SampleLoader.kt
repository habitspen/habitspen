package com.habitspen.app.notyet

import com.habitspen.core.data.FileSource
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.StageResult
import com.habitspen.core.data.WriteResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File

/**
 * **Load sample data**: restores the sample backup of `tool/make_sample_backup.py` the way a picked
 * backup file is restored (`stage-c.md §3.3`), so it replaces what is on the phone. Goes when
 * Stage D builds the Data screen.
 */
internal class SampleLoader(
    private val store: HabitStore,
    private val io: CoroutineDispatcher,
    private val file: () -> File,
) {
    /** False when the phone has no sample file that can be restored. */
    suspend fun load(): Boolean {
        val source = withContext(io) {
            val sample = file()
            if (sample.isFile) FileSource(sizeBytes = sample.length()) { sample.inputStream() } else null
        } ?: return false
        val read = store.backups.stageBackup(source) as? StageResult.Ready ?: return false
        return store.backups.restore(read.staged) is WriteResult.Saved
    }
}
