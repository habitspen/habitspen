package com.habitspen.core.database

import androidx.sqlite.SQLiteStatement
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId

private const val COL_ID = 0
private const val COL_NAME = 1
private const val COL_POSITION = 2
private const val COL_UPDATED_AT = 3
private const val COL_DELETED = 4

private const val PARAM_ID = 1
private const val PARAM_NAME = 2
private const val PARAM_POSITION = 3
private const val PARAM_UPDATED_AT = 4
private const val PARAM_DELETED = 5
private const val PARAM_DIRTY = 6
private const val PARAM_KNOWN = 7

/**
 * SQL constants for the `groups` table (04 §3, §4, HP14).
 */
public object GroupSql {
    /** Flutter's conditional upsert for `groups`. */
    public const val UPSERT: String =
        "INSERT INTO groups (id, name, position, updated_at, deleted, dirty, known) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT (id) DO UPDATE SET " +
            "name = excluded.name, position = excluded.position, updated_at = excluded.updated_at, " +
            "deleted = excluded.deleted, dirty = excluded.dirty, " +
            "known = CASE WHEN excluded.known = 1 THEN 1 ELSE groups.known END " +
            "WHERE groups.name IS NOT excluded.name OR groups.position IS NOT excluded.position OR " +
            "groups.updated_at IS NOT excluded.updated_at OR groups.deleted IS NOT excluded.deleted OR " +
            "groups.dirty IS NOT excluded.dirty OR (excluded.known = 1 AND groups.known IS NOT 1)"

    /** Reads all live Groups in display order (`position, name, id`). */
    public const val SELECT_LIVE: String =
        "SELECT id, name, position, updated_at, deleted FROM groups WHERE deleted = 0 ORDER BY position, name, id"

    /** Counts every stored row, deletion markers included (the server's stored limit). */
    public const val COUNT_STORED: String = "SELECT COUNT(*) FROM groups"

    /** Removes every row from `groups` during a wipe. */
    public const val DELETE_ALL: String = "DELETE FROM groups"
}

/**
 * Database row shape for table `groups` (04 §3).
 */
public data class GroupRow(
    /** Wire Group ID. */
    val id: String,
    /** Group name. */
    val name: String,
    /** Display order position. */
    val position: Int = 0,
    /** Last-modified UTC timestamp in milliseconds. */
    val updatedAt: Long = 0,
    /** True when this row is a deletion marker. */
    val deleted: Boolean = false,
) {
    /** Factory helpers for [GroupRow]. */
    public companion object {
        /** Builds a blanked deletion marker matching Flutter's `putGroup` shape. */
        public fun deletion(id: GroupId, updatedAt: Long): GroupRow = GroupRow(
            id = id.value,
            name = "",
            position = 0,
            updatedAt = updatedAt,
            deleted = true,
        )
    }
}

/**
 * Maps this [GroupRow] to a live [Group], or null when marked deleted (04 §4).
 */
public fun GroupRow.toGroup(): Group? {
    if (deleted) return null
    return Group(
        id = GroupId(id),
        name = name,
        position = position,
        updatedAt = updatedAt,
    )
}

/**
 * Converts this live [Group] into a [GroupRow] for persistence.
 */
public fun Group.toRow(): GroupRow = GroupRow(
    id = id.value,
    name = name,
    position = position,
    updatedAt = updatedAt,
    deleted = false,
)

/**
 * Write operations for the `groups` table, reachable only through [WriteTx].
 */
public class GroupWriter internal constructor(
    private val cache: StatementCache,
    private val changes: ChangeSetBuilder,
    private val onStatement: () -> Unit,
) {
    /** Upserts [row], updating [ChangeSet.groupsChanged] only when SQLite modified a row. */
    public fun put(row: GroupRow, dirty: Boolean, known: Boolean = false): Boolean {
        onStatement()
        cache.use(key = GroupSql.UPSERT, prepare = { it.prepare(GroupSql.UPSERT) }) { stmt ->
            bindGroupUpsert(stmt, row, dirty, known)
            stmt.step()
        }
        val changed = cache.changes() > 0
        if (changed) {
            changes.markGroupsChanged()
        }
        return changed
    }

    /** Upserts live [group], updating [ChangeSet.groupsChanged] only when SQLite modified a row. */
    public fun put(group: Group, dirty: Boolean, known: Boolean = false): Boolean =
        put(row = group.toRow(), dirty = dirty, known = known)
}

internal fun countStoredGroups(cache: StatementCache): Int =
    cache.use(key = GroupSql.COUNT_STORED, prepare = { it.prepare(GroupSql.COUNT_STORED) }) { stmt ->
        if (stmt.step()) stmt.getInt(0) else 0
    }

internal fun readLiveGroups(cache: StatementCache): List<Group> =
    cache.use(key = GroupSql.SELECT_LIVE, prepare = { it.prepare(GroupSql.SELECT_LIVE) }) { stmt ->
        val out = ArrayList<Group>()
        while (stmt.step()) {
            readGroupRow(stmt).toGroup()?.let(out::add)
        }
        out.toList()
    }

private fun bindGroupUpsert(stmt: SQLiteStatement, row: GroupRow, dirty: Boolean, known: Boolean) {
    stmt.bindText(PARAM_ID, row.id)
    stmt.bindText(PARAM_NAME, if (row.deleted) "" else row.name)
    stmt.bindInt(index = PARAM_POSITION, value = if (row.deleted) 0 else row.position)
    stmt.bindLong(PARAM_UPDATED_AT, row.updatedAt)
    stmt.bindBool(PARAM_DELETED, row.deleted)
    stmt.bindBool(PARAM_DIRTY, dirty)
    stmt.bindBool(PARAM_KNOWN, known)
}

internal fun readGroupRow(stmt: SQLiteStatement): GroupRow = GroupRow(
    id = stmt.getText(COL_ID),
    name = stmt.getText(COL_NAME),
    position = stmt.getInt(COL_POSITION),
    updatedAt = stmt.getLong(COL_UPDATED_AT),
    deleted = stmt.getInt(COL_DELETED) == 1,
)
