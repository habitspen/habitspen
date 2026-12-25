package com.habitspen.core.database

import androidx.sqlite.SQLiteStatement
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.PaletteColor

private const val COL_ID = 0
private const val COL_NAME = 1
private const val COL_COLOR = 2
private const val COL_IS_MAIN = 3
private const val COL_POSITION = 4
private const val COL_UPDATED_AT = 5
private const val COL_DELETED = 6

private const val PARAM_ID = 1
private const val PARAM_NAME = 2
private const val PARAM_COLOR = 3
private const val PARAM_IS_MAIN = 4
private const val PARAM_POSITION = 5
private const val PARAM_UPDATED_AT = 6
private const val PARAM_DELETED = 7
private const val PARAM_DIRTY = 8
private const val PARAM_KNOWN = 9

/**
 * SQL constants for the `journals` table (04 §3, §4, HP14).
 */
public object JournalSql {
    /** Flutter's conditional upsert for `journals`. */
    public const val UPSERT: String =
        "INSERT INTO journals (id, name, color, is_main, position, updated_at, deleted, dirty, known) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT (id) DO UPDATE SET " +
            "name = excluded.name, color = excluded.color, is_main = excluded.is_main, " +
            "position = excluded.position, updated_at = excluded.updated_at, deleted = excluded.deleted, " +
            "dirty = excluded.dirty, known = CASE WHEN excluded.known = 1 THEN 1 ELSE journals.known END " +
            "WHERE journals.name IS NOT excluded.name OR journals.color IS NOT excluded.color OR " +
            "journals.is_main IS NOT excluded.is_main OR journals.position IS NOT excluded.position OR " +
            "journals.updated_at IS NOT excluded.updated_at OR journals.deleted IS NOT excluded.deleted OR " +
            "journals.dirty IS NOT excluded.dirty OR (excluded.known = 1 AND journals.known IS NOT 1)"

    /** Reads all live journals in display order (`is_main DESC, position, name, id`). */
    public const val SELECT_LIVE: String =
        "SELECT id, name, color, is_main, position, updated_at, deleted FROM journals " +
            "WHERE deleted = 0 ORDER BY is_main DESC, position, name, id"

    /** Removes every row from `journals` during a wipe. */
    public const val DELETE_ALL: String = "DELETE FROM journals"
}

/**
 * Database row shape for table `journals` (04 §3).
 */
public data class JournalRow(
    /** Wire journal ID. */
    val id: String,
    /** Journal name. */
    val name: String,
    /** Wire palette colour key. */
    val color: String = PaletteColor.ORANGE.wire,
    /** True when this is the non-deletable main journal. */
    val isMain: Boolean = false,
    /** Display order position. */
    val position: Int = 0,
    /** Last-modified UTC timestamp in milliseconds. */
    val updatedAt: Long = 0,
    /** True when this row is a deletion marker. */
    val deleted: Boolean = false,
) {
    /** Factory helpers for [JournalRow]. */
    public companion object {
        /** Builds a blanked deletion marker matching Flutter's `putJournal` shape. */
        public fun deletion(id: JournalId, updatedAt: Long): JournalRow = JournalRow(
            id = id.value,
            name = "",
            color = PaletteColor.ORANGE.wire,
            isMain = false,
            position = 0,
            updatedAt = updatedAt,
            deleted = true,
        )
    }
}

/**
 * Maps this [JournalRow] to a live [Journal], or null when marked deleted (04 §4).
 */
public fun JournalRow.toJournal(): Journal? {
    if (deleted) return null
    return Journal(
        id = JournalId(id),
        name = name,
        color = PaletteColor.fromWire(color),
        isMain = isMain,
        position = position,
        updatedAt = updatedAt,
    )
}

/**
 * Converts this live [Journal] into a [JournalRow] for persistence.
 */
public fun Journal.toRow(): JournalRow = JournalRow(
    id = id.value,
    name = name,
    color = color.wire,
    isMain = isMain,
    position = position,
    updatedAt = updatedAt,
    deleted = false,
)

/**
 * Write operations for the `journals` table, reachable only through [WriteTx].
 */
public class JournalWriter internal constructor(
    private val cache: StatementCache,
    private val changes: ChangeSetBuilder,
    private val onStatement: () -> Unit,
) {
    /** Upserts [row], updating [ChangeSet.journalsChanged] only when SQLite modified a row. */
    public fun put(row: JournalRow, dirty: Boolean, known: Boolean = false): Boolean {
        onStatement()
        cache.use(key = JournalSql.UPSERT, prepare = { it.prepare(JournalSql.UPSERT) }) { stmt ->
            bindJournalUpsert(stmt, row, dirty, known)
            stmt.step()
        }
        val changed = cache.changes() > 0
        if (changed) {
            changes.markJournalsChanged()
        }
        return changed
    }

    /** Upserts live [journal], updating [ChangeSet.journalsChanged] only when SQLite modified a row. */
    public fun put(journal: Journal, dirty: Boolean, known: Boolean = false): Boolean =
        put(row = journal.toRow(), dirty = dirty, known = known)
}

internal fun readLiveJournals(cache: StatementCache): List<Journal> =
    cache.use(key = JournalSql.SELECT_LIVE, prepare = { it.prepare(JournalSql.SELECT_LIVE) }) { stmt ->
        val out = ArrayList<Journal>()
        while (stmt.step()) {
            readJournalRow(stmt).toJournal()?.let(out::add)
        }
        out.toList()
    }

private fun bindJournalUpsert(stmt: SQLiteStatement, row: JournalRow, dirty: Boolean, known: Boolean) {
    val effective = if (row.deleted) JournalRow.deletion(JournalId(row.id), row.updatedAt) else row
    stmt.bindText(PARAM_ID, effective.id)
    stmt.bindText(PARAM_NAME, effective.name)
    stmt.bindText(PARAM_COLOR, effective.color)
    stmt.bindBool(PARAM_IS_MAIN, effective.isMain)
    stmt.bindInt(index = PARAM_POSITION, value = effective.position)
    stmt.bindLong(PARAM_UPDATED_AT, effective.updatedAt)
    stmt.bindBool(PARAM_DELETED, effective.deleted)
    stmt.bindBool(PARAM_DIRTY, dirty)
    stmt.bindBool(PARAM_KNOWN, known)
}

internal fun readJournalRow(stmt: SQLiteStatement): JournalRow = JournalRow(
    id = stmt.getText(COL_ID),
    name = stmt.getText(COL_NAME),
    color = stmt.getText(COL_COLOR),
    isMain = stmt.getInt(COL_IS_MAIN) == 1,
    position = stmt.getInt(COL_POSITION),
    updatedAt = stmt.getLong(COL_UPDATED_AT),
    deleted = stmt.getInt(COL_DELETED) == 1,
)
