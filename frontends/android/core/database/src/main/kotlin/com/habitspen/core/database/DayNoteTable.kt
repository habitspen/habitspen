package com.habitspen.core.database

import androidx.sqlite.SQLiteStatement
import com.habitspen.core.model.DayNote
import com.habitspen.core.model.parseWireDay
import java.time.LocalDate

private const val COL_DAY = 0
private const val COL_NOTE = 1
private const val COL_UPDATED_AT = 2
private const val COL_DELETED = 3

private const val PARAM_DAY = 1
private const val PARAM_NOTE = 2
private const val PARAM_UPDATED_AT = 3
private const val PARAM_DELETED = 4
private const val PARAM_DIRTY = 5
private const val PARAM_KNOWN = 6

/**
 * SQL constants for the `day_notes` table (04 §3, §4, HP14).
 */
public object DayNoteSql {
    /** Flutter's conditional upsert for `day_notes`. */
    public const val UPSERT: String =
        "INSERT INTO day_notes (day, note, updated_at, deleted, dirty, known) " +
            "VALUES (?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT (day) DO UPDATE SET " +
            "note = excluded.note, updated_at = excluded.updated_at, deleted = excluded.deleted, " +
            "dirty = excluded.dirty, known = CASE WHEN excluded.known = 1 THEN 1 ELSE day_notes.known END " +
            "WHERE day_notes.note IS NOT excluded.note OR day_notes.updated_at IS NOT excluded.updated_at OR " +
            "day_notes.deleted IS NOT excluded.deleted OR day_notes.dirty IS NOT excluded.dirty OR " +
            "(excluded.known = 1 AND day_notes.known IS NOT 1)"

    /** Reads one day-note row (including deleted rows). */
    public const val SELECT_ONE: String =
        "SELECT day, note, updated_at, deleted FROM day_notes WHERE day = ?"

    /** Removes every row from `day_notes` during a wipe. */
    public const val DELETE_ALL: String = "DELETE FROM day_notes"
}

/**
 * Database row shape for table `day_notes` (04 §3).
 */
public data class DayNoteRow(
    /** Wire calendar day (`YYYY-MM-DD`). */
    val day: String,
    /** Trimmed note text (empty when deleted). */
    val note: String,
    /** Last-modified UTC timestamp in milliseconds. */
    val updatedAt: Long = 0,
    /** True when this row is a deletion marker. */
    val deleted: Boolean = false,
) {
    /** Factory helpers for [DayNoteRow]. */
    public companion object {
        /** Builds a blanked deletion marker matching Flutter's `_blankDeleted` shape. */
        public fun deletion(day: LocalDate, updatedAt: Long): DayNoteRow = DayNoteRow(
            day = day.toString(),
            note = "",
            updatedAt = updatedAt,
            deleted = true,
        )
    }
}

/**
 * Maps this [DayNoteRow] to a live [DayNote], or null when deleted or carrying an invalid date (04 §4).
 */
public fun DayNoteRow.toDayNote(): DayNote? {
    if (deleted) return null
    val parsedDay = parseWireDay(day) ?: return null
    return DayNote(
        day = parsedDay,
        note = note,
        updatedAt = updatedAt,
    )
}

/**
 * Converts this live [DayNote] into a [DayNoteRow] for persistence.
 */
public fun DayNote.toRow(): DayNoteRow = DayNoteRow(
    day = day.toString(),
    note = note,
    updatedAt = updatedAt,
    deleted = false,
)

/**
 * Write operations for the `day_notes` table, reachable only through [WriteTx].
 */
public class DayNoteWriter internal constructor(
    private val cache: StatementCache,
    private val changes: ChangeSetBuilder,
    private val onStatement: () -> Unit,
) {
    /** Upserts [row], updating [ChangeSet.dayNotesChanged] only when SQLite modified a row. */
    public fun put(row: DayNoteRow, dirty: Boolean, known: Boolean = false): Boolean {
        onStatement()
        cache.use(key = DayNoteSql.UPSERT, prepare = { it.prepare(DayNoteSql.UPSERT) }) { stmt ->
            stmt.bindText(PARAM_DAY, row.day)
            stmt.bindText(PARAM_NOTE, if (row.deleted) "" else row.note)
            stmt.bindLong(PARAM_UPDATED_AT, row.updatedAt)
            stmt.bindBool(PARAM_DELETED, row.deleted)
            stmt.bindBool(PARAM_DIRTY, dirty)
            stmt.bindBool(PARAM_KNOWN, known)
            stmt.step()
        }
        val changed = cache.changes() > 0
        if (changed) {
            changes.markDayNotesChanged()
        }
        return changed
    }

    /** Upserts live [dayNote], updating [ChangeSet.dayNotesChanged] only when SQLite modified a row. */
    public fun put(dayNote: DayNote, dirty: Boolean, known: Boolean = false): Boolean =
        put(row = dayNote.toRow(), dirty = dirty, known = known)

    /** Reads the stored row for [day] (including deletions), or null if absent. */
    public fun findRow(day: LocalDate): DayNoteRow? = readDayNoteRow(cache, day.toString())
}

internal fun readDayNoteRow(cache: StatementCache, day: String): DayNoteRow? =
    cache.use(key = DayNoteSql.SELECT_ONE, prepare = { it.prepare(DayNoteSql.SELECT_ONE) }) { stmt ->
        stmt.bindText(PARAM_DAY, day)
        if (stmt.step()) dayNoteRowOf(stmt) else null
    }

/** The row a statement stands on, its columns in [DayNoteSql.SELECT_ONE]'s order. */
internal fun dayNoteRowOf(stmt: SQLiteStatement): DayNoteRow = DayNoteRow(
    day = stmt.getText(COL_DAY),
    note = stmt.getText(COL_NOTE),
    updatedAt = stmt.getLong(COL_UPDATED_AT),
    deleted = stmt.getInt(COL_DELETED) == 1,
)
