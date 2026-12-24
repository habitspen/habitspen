package com.habitspen.core.database

import com.habitspen.core.model.DayNote
import com.habitspen.core.model.Entry

/** Every stored habit, one row at a time in Habit order, so a row that can't be read is named. */
public fun SnapshotReads.forEachHabitRow(action: (HabitRow) -> Unit) {
    cache.use(key = HabitSql.SELECT_LIVE, prepare = { it.prepare(HabitSql.SELECT_LIVE) }) { statement ->
        while (statement.step()) action(habitRowOf(statement))
    }
}

/**
 * Every live logged day with its note, oldest first, one at a time. A day that doesn't exist on
 * the calendar is left out: no screen ever shows it.
 */
public fun SnapshotReads.forEachEntry(action: (Entry) -> Unit) {
    cache.use(key = BackupSql.SELECT_ENTRIES, prepare = { it.prepare(BackupSql.SELECT_ENTRIES) }) { statement ->
        while (statement.step()) entryRowOf(statement).toEntry()?.let(action)
    }
}

/** Every live day note, oldest first, one at a time. */
public fun SnapshotReads.forEachDayNote(action: (DayNote) -> Unit) {
    cache.use(key = BackupSql.SELECT_DAY_NOTES, prepare = { it.prepare(BackupSql.SELECT_DAY_NOTES) }) { statement ->
        while (statement.step()) dayNoteRowOf(statement).toDayNote()?.let(action)
    }
}

/** SQL constants for what a backup reads (HP14). */
public object BackupSql {
    /** Every live entry with its note, by day and habit. */
    public const val SELECT_ENTRIES: String =
        "SELECT habit_id, day, value, note, updated_at, deleted FROM entries WHERE deleted = 0 ORDER BY day, habit_id"

    /** Every live day note by day. */
    public const val SELECT_DAY_NOTES: String =
        "SELECT day, note, updated_at, deleted FROM day_notes WHERE deleted = 0 ORDER BY day"
}
