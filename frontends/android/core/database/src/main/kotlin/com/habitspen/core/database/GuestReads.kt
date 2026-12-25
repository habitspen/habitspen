package com.habitspen.core.database

/** How many live journal entries each day has, by wire day. */
public fun SnapshotReads.journalEntriesPerDay(): Map<String, Int> =
    cache.use(key = GuestSql.ENTRIES_PER_DAY, prepare = { it.prepare(GuestSql.ENTRIES_PER_DAY) }) { stmt ->
        buildMap { while (stmt.step()) put(stmt.getText(0), stmt.getInt(1)) }
    }

/** How many days have a note. */
public fun SnapshotReads.dayNoteCount(): Int =
    cache.singleIntOrNull(key = GuestSql.DAY_NOTES, prepare = { it.prepare(GuestSql.DAY_NOTES) }) ?: 0

/** How many ticks and values are logged. */
public fun SnapshotReads.loggedDayCount(): Int =
    cache.singleIntOrNull(key = GuestSql.LOGGED_DAYS, prepare = { it.prepare(GuestSql.LOGGED_DAYS) }) ?: 0

/** SQL for counting what a guest's phone holds. */
internal object GuestSql {
    const val ENTRIES_PER_DAY: String = "SELECT day, COUNT(*) FROM journal_entries WHERE deleted = 0 GROUP BY day"

    const val DAY_NOTES: String =
        "SELECT COUNT(*) FROM day_notes WHERE deleted = 0 AND TRIM(note, ' ' || char(9, 10, 13)) <> ''"

    const val LOGGED_DAYS: String = "SELECT COUNT(*) FROM entries WHERE deleted = 0"
}
