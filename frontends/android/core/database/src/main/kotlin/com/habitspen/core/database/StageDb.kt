package com.habitspen.core.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.habitspen.core.model.BackupRecord
import com.habitspen.core.model.RecordKind
import java.io.File

/** What the stage holds, counted (04b §3.2). */
public data class StageCounts(
    /** Every habit, archived ones included. */
    val habits: Int,
    /** Habits that aren't archived. */
    val activeHabits: Int,
    /** Routines. */
    val routines: Int,
    /** Groups. */
    val groups: Int,
    /** Logged habit-days. */
    val entries: Int,
    /** Journals. */
    val journals: Int,
    /** Journal entries. */
    val journalEntries: Int,
    /** The most journal entries on one day. */
    val busiestDay: Int,
    /** Custom prompts. */
    val prompts: Int,
    /** Journals besides a main one. */
    val otherJournals: Int,
)

/**
 * The throw-away database every restore and import passes through (ADR 0011): the app's own
 * tables in a file of their own, filled in one transaction and only then copied into `habits.db`.
 */
public class StageDb private constructor(private val cache: StatementCache) : AutoCloseable {
    private val tx = WriteTx(cache = cache, changes = ChangeSetBuilder(keepsKeys = false), onStatement = {})

    /** Forgets every row of one kind. */
    public fun clear(kind: RecordKind) {
        tx.execute(StageSql.deleteAll(kind))
    }

    /** Keeps [record]; false when its key is already there. */
    public fun add(record: BackupRecord): Boolean {
        if (holds(record)) return false
        write(record)
        return true
    }

    /** Keeps [record] in place of one with the same key; true when the key is new. */
    public fun put(record: BackupRecord): Boolean {
        val isNew = !holds(record)
        write(record)
        return isNew
    }

    private fun write(record: BackupRecord) {
        when (record) {
            is BackupRecord.OfRoutine -> tx.routines.put(record.value, dirty = true)
            is BackupRecord.OfGroup -> tx.groups.put(record.value, dirty = true)
            is BackupRecord.OfHabit -> tx.habits.put(record.value, dirty = true)
            is BackupRecord.OfEntry -> tx.entries.put(record.value, dirty = true)
            is BackupRecord.OfDayNote -> tx.dayNotes.put(record.value, dirty = true)
            is BackupRecord.OfJournal -> tx.journals.put(record.value, dirty = true)
            is BackupRecord.OfJournalEntry -> tx.journalEntries.put(record.value, dirty = true)
            is BackupRecord.OfPrompt -> tx.journalPrompts.put(record.value, dirty = true)
        }
    }

    /**
     * The checks that need the whole file: true when a row points at a record that isn't there,
     * a value doesn't fit its habit, or there are journals and not exactly one of them is main.
     */
    public fun hasBrokenLinks(): Boolean = StageSql.BROKEN_LINKS.any { link -> cache.oneShot(link.make) { it.step() } }

    /** A Group the file doesn't hold leaves the habit ungrouped, as the server does. */
    public fun ungroupUnknownGroups() {
        cache.execOneShot { it.prepare(StageSql.UNGROUP_UNKNOWN) }
    }

    /** Counts what the stage holds. */
    public fun counts(): StageCounts = StageCounts(
        habits = number { it.prepare(StageSql.COUNT_HABITS) },
        activeHabits = number { it.prepare(StageSql.COUNT_ACTIVE_HABITS) },
        routines = number { it.prepare(StageSql.COUNT_ROUTINES) },
        groups = number { it.prepare(StageSql.COUNT_GROUPS) },
        entries = number { it.prepare(StageSql.COUNT_ENTRIES) },
        journals = number { it.prepare(StageSql.COUNT_JOURNALS) },
        journalEntries = number { it.prepare(StageSql.COUNT_JOURNAL_ENTRIES) },
        busiestDay = number { it.prepare(StageSql.BUSIEST_DAY) },
        prompts = number { it.prepare(StageSql.COUNT_PROMPTS) },
        otherJournals = number { it.prepare(StageSql.COUNT_OTHER_JOURNALS) },
    )

    /** Writes the rows to the file; call once, after the last [add]. */
    public fun finish() {
        cache.exec(ConnectionSql.COMMIT) { it.prepare(ConnectionSql.COMMIT) }
    }

    override fun close() {
        cache.close()
    }

    private fun holds(record: BackupRecord): Boolean {
        val statement = StageSql.holds(record)
        return cache.use(key = statement.key, prepare = statement.make) { found ->
            for ((index, part) in keyOf(record).withIndex()) found.bindText(index + 1, part)
            found.step()
        }
    }

    private fun keyOf(record: BackupRecord): List<String> = when (record) {
        is BackupRecord.OfRoutine -> listOf(record.value.id.value)
        is BackupRecord.OfGroup -> listOf(record.value.id.value)
        is BackupRecord.OfHabit -> listOf(record.value.id.value)
        is BackupRecord.OfEntry -> listOf(record.value.habitId.value, record.value.day.toString())
        is BackupRecord.OfDayNote -> listOf(record.value.day.toString())
        is BackupRecord.OfJournal -> listOf(record.value.id.value)
        is BackupRecord.OfJournalEntry -> listOf(record.value.id.value)
        is BackupRecord.OfPrompt -> listOf(record.value.id.value)
    }

    // Zero when there is nothing to count.
    private fun number(prepare: (SQLiteConnection) -> SQLiteStatement): Int =
        cache.oneShot(prepare) { if (it.step() && !it.isNull(0)) it.getInt(0) else 0 }

    /** Makes an empty stage, or reads one back. */
    public companion object {
        /** Reads what a finished stage in [file] holds; every row of it counts as unsent. */
        public fun <T> readBack(file: File, block: SnapshotReads.() -> T): T {
            val cache = StatementCache(BundledSQLiteDriver().open(file.path, SQLITE_OPEN_READWRITE))
            try {
                return SnapshotReads(cache).block()
            } finally {
                cache.close()
            }
        }

        /** A new, empty stage in [file]; what was there goes. */
        public fun create(file: File): StageDb {
            file.delete()
            file.parentFile?.mkdirs()
            val flags = SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE
            val cache = StatementCache(BundledSQLiteDriver().open(file.path, flags))
            // Nothing here has to survive a crash: the file is deleted and made again.
            cache.execOneShot { it.prepare(StageSql.NO_JOURNAL) }
            cache.execOneShot { it.prepare(StageSql.NO_SYNC) }
            Schema.createFresh(cache)
            cache.exec(ConnectionSql.BEGIN_IMMEDIATE) { it.prepare(ConnectionSql.BEGIN_IMMEDIATE) }
            return StageDb(cache)
        }
    }
}

/** [block]'s answer, or null when SQLite could not write the stage (a full disk, as a rule). */
public fun <T : Any> unlessSqliteFails(block: () -> T): T? = try {
    block()
} catch (_: SQLiteException) {
    null
}
