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
                for (sql in tableStatements() + connectionStatements() + stageStatements()) {
                    conn.prepare(sql).use { }
                }
                // The copy statements need a stage beside the database: its own file will do.
                conn.prepare(RestoreSql.ATTACH).use { attach ->
                    attach.bindText(1, temp.file.path)
                    attach.step()
                }
                val copies = RestoreSql.COPY_ALL.map { it.key } + RestoreSql.SAME_COUNTS
                for (sql in copies + mergeStatements() + RestoreSql.DETACH) {
                    conn.prepare(sql).use { }
                }
            } finally {
                conn.close()
            }
        }
    }

    private fun mergeStatements(): List<String> = MergeSql.ADD_ALL.map { it.key } + listOf(
        MergeSql.COUNT_ACTIVE_HABITS,
        MergeSql.COUNT_HABITS,
        MergeSql.COUNT_ROUTINES,
        MergeSql.COUNT_JOURNALS,
        MergeSql.COUNT_STORED_JOURNALS,
        MergeSql.COUNT_JOURNAL_ENTRIES,
        MergeSql.COUNT_PROMPTS,
        MergeSql.COUNT_STORED_ENTRIES,
        MergeSql.BUSIEST_MERGED_DAY,
    )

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
        JournalEntrySql.DELETE_OF_JOURNAL,
        JournalEntrySql.DELETE_ALL,
        JournalReadSql.SELECT_LIVE_NEWEST_FIRST,
        JournalReadSql.SELECT_LIVE_BY_HABIT,
        JournalReadSql.COUNT_LIVE,
        JournalReadSql.COUNT_LIVE_ON_DAY,
        JournalReadSql.SELECT_MOODS_BETWEEN,
        JournalReadSql.COUNT_STORED_JOURNALS,
        JournalReadSql.SELECT_NOTES_OF_HABIT,
        JournalPromptSql.UPSERT,
        JournalPromptSql.SELECT_LIVE,
        JournalPromptSql.DELETE_ALL,
        MetaSql.SELECT_VALUE,
        MetaSql.SELECT_ALL,
        MetaSql.UPSERT,
        MetaSql.DELETE_KEY,
        MetaSql.DELETE_ALL,
    )

    private fun stageStatements(): List<String> = listOf(
        StageSql.NO_JOURNAL,
        StageSql.NO_SYNC,
        StageSql.HOLDS_ROUTINE,
        StageSql.HOLDS_GROUP,
        StageSql.HOLDS_HABIT,
        StageSql.HOLDS_ENTRY,
        StageSql.HOLDS_DAY_NOTE,
        StageSql.HOLDS_JOURNAL,
        StageSql.HOLDS_JOURNAL_ENTRY,
        StageSql.HOLDS_PROMPT,
        StageSql.UNGROUP_UNKNOWN,
        StageSql.COUNT_HABITS,
        StageSql.COUNT_ACTIVE_HABITS,
        StageSql.COUNT_ROUTINES,
        StageSql.COUNT_GROUPS,
        StageSql.COUNT_ENTRIES,
        StageSql.COUNT_DAY_NOTES,
        StageSql.COUNT_JOURNALS,
        StageSql.COUNT_JOURNAL_ENTRIES,
        StageSql.COUNT_PROMPTS,
        StageSql.COUNT_OTHER_JOURNALS,
        StageSql.BUSIEST_DAY,
        BackupSql.SELECT_ENTRIES,
        BackupSql.SELECT_DAY_NOTES,
    ) + StageSql.BROKEN_LINKS.map { it.key }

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
