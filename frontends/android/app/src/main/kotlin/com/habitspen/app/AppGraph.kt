package com.habitspen.app

import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.OpenResult
import com.habitspen.core.database.WriteGate
import com.habitspen.core.model.SystemZoneClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.time.Clock

/**
 * Hand-written process-wide dependency graph (ADR 0004).
 *
 * Dispatchers are constructor defaults so detekt's InjectDispatcher rule stays happy
 * and tests can substitute test dispatchers directly. Constructing [AppGraph] touches no disk.
 */
class AppGraph(
    dbFile: File,
    freeBytes: () -> Long,
    val clock: Clock = SystemZoneClock,
    val io: CoroutineDispatcher = Dispatchers.IO,
    val default: CoroutineDispatcher = Dispatchers.Default,
    val writer: CoroutineDispatcher = io.limitedParallelism(1),
) {
    val db: HabitsDb = HabitsDb(file = dbFile, io = io, freeBytes = freeBytes)

    private val gate: WriteGate = WriteGate(db = db, writer = writer) { null }

    /**
     * Opens `habits.db` via [WriteGate] on [writer] and returns the number of saved habits
     * (Stage A5 preview probe, replaced by `HabitStore` in Stage A6).
     */
    suspend fun savedHabitCount(): Int = gate.exclusive {
        val count = when (open()) {
            is OpenResult.Ready -> read { habits().items.size }
            is OpenResult.CannotOpen -> -1
        }
        skipPublish()
        count
    }
}
