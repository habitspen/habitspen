package com.habitspen.core.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import java.nio.charset.StandardCharsets
import java.time.LocalDate

/**
 * Helper JVM entrypoint spawned by [CrashRecoveryTest] to simulate a hard process kill
 * (`destroyForcibly()`) between two commits and in the middle of an uncommitted transaction.
 */
public object CrashWriterMain {
    private val BASE_DAY: LocalDate = LocalDate.of(2026, 12, 22)

    /** Spawns writes to `args[0]` in mode `args[1]` (`between_commits` or `mid_commit`), signals READY, and waits. */
    @JvmStatic
    public fun main(args: Array<String>) {
        val dbPath = args[0]
        val mode = args[1]
        val driver = BundledSQLiteDriver()
        val conn = driver.open(dbPath, SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE)
        val cache = StatementCache(conn)
        cache.execOneShot { it.prepare(ConnectionSql.PRAGMA_BUSY_TIMEOUT) }
        cache.execOneShot { it.prepare(ConnectionSql.PRAGMA_FOREIGN_KEYS_OFF) }
        cache.execOneShot { it.prepare(ConnectionSql.PRAGMA_JOURNAL_MODE_WAL) }
        cache.execOneShot { it.prepare(ConnectionSql.PRAGMA_SYNCHRONOUS_NORMAL) }

        val version = cache.singleIntOrNull(
            key = ConnectionSql.PRAGMA_USER_VERSION,
            prepare = { it.prepare(ConnectionSql.PRAGMA_USER_VERSION) },
        ) ?: 0
        if (version == 0) {
            cache.exec(ConnectionSql.BEGIN_IMMEDIATE) { it.prepare(ConnectionSql.BEGIN_IMMEDIATE) }
            Schema.createFresh(cache)
            cache.exec(ConnectionSql.COMMIT) { it.prepare(ConnectionSql.COMMIT) }
        }

        // Commit batch 1 (5 habits + cursor).
        cache.exec(ConnectionSql.BEGIN_IMMEDIATE) { it.prepare(ConnectionSql.BEGIN_IMMEDIATE) }
        val tx1 = WriteTx(cache, ChangeSetBuilder()) {}
        for (index in 1..5) {
            tx1.habits.put(sampleHabit("committed-$index", index), dirty = true)
        }
        tx1.meta.set(MetaKey.CURSOR, "batch-1")
        cache.exec(ConnectionSql.COMMIT) { it.prepare(ConnectionSql.COMMIT) }

        if (mode == "mid_commit") {
            // Begin batch 2 and leave it uncommitted when killed.
            cache.exec(ConnectionSql.BEGIN_IMMEDIATE) { it.prepare(ConnectionSql.BEGIN_IMMEDIATE) }
            val tx2 = WriteTx(cache, ChangeSetBuilder()) {}
            for (index in 1..5) {
                tx2.habits.put(sampleHabit("uncommitted-$index", 10 + index), dirty = true)
            }
            tx2.meta.set(MetaKey.CURSOR, "batch-2-half")
        }

        System.out.write("READY\n".toByteArray(StandardCharsets.UTF_8))
        System.out.flush()
        // Wait indefinitely until parent invokes destroyForcibly().
        System.`in`.read()
    }

    private fun sampleHabit(id: String, position: Int): Habit = Habit(
        id = HabitId(id),
        name = "Habit $id",
        kind = HabitKind.CHECK,
        startDate = BASE_DAY,
        schedule = listOf(ScheduleSegment(BASE_DAY, WeekdayMask.EVERY_DAY)),
        position = position,
        updatedAt = 1_000L + position,
    )
}
