package com.habitspen.core.testing

import com.habitspen.core.data.BackupFiles
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.ServerAccess
import kotlinx.coroutines.CoroutineDispatcher
import java.io.File
import java.time.Clock

private const val DEFAULT_TEST_BUDGET_BYTES = 4L * 1024L * 1024L

/**
 * Temporary [HabitStore] backed by a real on-disk [TempHabitsDb], closing both on [close].
 */
public class TempHabitStore private constructor(
    private val tempDb: TempHabitsDb,
    /** Store instance attached to the temporary database. */
    public val store: HabitStore,
) : AutoCloseable {

    /** Closes [store] and deletes the temporary database directory. */
    override fun close() {
        store.close()
        tempDb.close()
    }

    /** Factory helpers for [TempHabitStore]. */
    public companion object {
        /** Creates an unopened [HabitStore] over a fresh temporary database. */
        public fun create(
            clock: Clock,
            dispatcher: CoroutineDispatcher,
            budgetBytes: Long = DEFAULT_TEST_BUDGET_BYTES,
            server: ServerAccess = noServer(dispatcher),
        ): TempHabitStore {
            val tempDb = TempHabitsDb.create(io = dispatcher)
            val store = HabitStore(
                db = tempDb.db,
                clock = clock,
                writer = dispatcher,
                figureBudgetBytes = budgetBytes,
                backupFiles = BackupFiles(
                    folder = File(tempDb.directory, "import"),
                    freeBytes = { Long.MAX_VALUE },
                    io = dispatcher,
                ),
                server = server,
            )
            return TempHabitStore(tempDb = tempDb, store = store)
        }
    }
}
