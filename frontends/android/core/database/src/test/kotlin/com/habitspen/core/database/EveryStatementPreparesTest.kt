package com.habitspen.core.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/**
 * Prepares every DML and query constant from every `*Sql` object against a freshly created
 * `habits.db` so typos or missing columns fail immediately (04 §10, ADR 0007). Parity: SY-01.
 */
public class EveryStatementPreparesTest {

    @Test
    public fun `every table and connection SQL constant prepares cleanly against a fresh database`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            temp.db.close()
            val conn = BundledSQLiteDriver().open(temp.file.path, SQLITE_OPEN_READWRITE)
            try {
                for (sql in tableStatements() + connectionStatements()) {
                    conn.prepare(sql).use { }
                }
            } finally {
                conn.close()
            }
        }
    }

    private fun tableStatements(): List<String> = listOf(
        RoutineSql.UPSERT,
        RoutineSql.SELECT_LIVE,
        RoutineSql.DELETE_ALL,
        GroupSql.UPSERT,
        GroupSql.SELECT_LIVE,
        GroupSql.DELETE_ALL,
        HabitSql.UPSERT,
        HabitSql.SELECT_LIVE,
        HabitSql.SELECT_BY_ID,
        HabitSql.DELETE_ALL,
        EntrySql.UPSERT,
        EntrySql.SELECT_LIVE_VALUES,
        EntrySql.SELECT_LIVE_VALUES_FOR_HABIT,
        EntrySql.SELECT_ONE,
        EntrySql.SELECT_HABITS_WITH_NOTE_ON_DAY,
        EntrySql.SELECT_NOTED_ENTRIES,
        EntrySql.DELETE_ALL,
        DayNoteSql.UPSERT,
        DayNoteSql.SELECT_ONE,
        DayNoteSql.DELETE_ALL,
        JournalSql.UPSERT,
        JournalSql.SELECT_LIVE,
        JournalSql.DELETE_ALL,
        JournalEntrySql.UPSERT,
        JournalEntrySql.SELECT_ONE,
        JournalEntrySql.DELETE_ALL,
        JournalPromptSql.UPSERT,
        JournalPromptSql.SELECT_LIVE,
        JournalPromptSql.DELETE_ALL,
        MetaSql.SELECT_VALUE,
        MetaSql.SELECT_ALL,
        MetaSql.UPSERT,
        MetaSql.DELETE_KEY,
        MetaSql.DELETE_ALL,
    )

    private fun connectionStatements(): List<String> = listOf(
        ConnectionSql.PRAGMA_BUSY_TIMEOUT,
        ConnectionSql.PRAGMA_FOREIGN_KEYS_OFF,
        ConnectionSql.PRAGMA_JOURNAL_MODE_WAL,
        ConnectionSql.PRAGMA_SYNCHRONOUS_NORMAL,
        ConnectionSql.PRAGMA_USER_VERSION,
        ConnectionSql.PRAGMA_QUICK_CHECK,
        ConnectionSql.PRAGMA_WAL_CHECKPOINT_TRUNCATE,
        ConnectionSql.PRAGMA_SHRINK_MEMORY,
        ConnectionSql.VACUUM,
        ConnectionSql.BEGIN_IMMEDIATE,
        ConnectionSql.BEGIN_READ,
        ConnectionSql.COMMIT,
        ConnectionSql.ROLLBACK,
        ConnectionSql.SELECT_CHANGES,
        ConnectionSql.SELECT_FIRST_USER_TABLE,
    )
}
