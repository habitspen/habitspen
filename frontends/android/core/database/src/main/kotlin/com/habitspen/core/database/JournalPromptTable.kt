package com.habitspen.core.database

import androidx.sqlite.SQLiteStatement
import com.habitspen.core.model.JournalPrompt
import com.habitspen.core.model.PromptId

private const val COL_ID = 0
private const val COL_TEXT = 1
private const val COL_POSITION = 2
private const val COL_UPDATED_AT = 3
private const val COL_DELETED = 4

private const val PARAM_ID = 1
private const val PARAM_TEXT = 2
private const val PARAM_POSITION = 3
private const val PARAM_UPDATED_AT = 4
private const val PARAM_DELETED = 5
private const val PARAM_DIRTY = 6
private const val PARAM_KNOWN = 7

/**
 * SQL constants for the `journal_prompts` table (04 §3, §4, HP14).
 */
public object JournalPromptSql {
    /** Flutter's conditional upsert for `journal_prompts`. */
    public const val UPSERT: String =
        "INSERT INTO journal_prompts (id, text, position, updated_at, deleted, dirty, known) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT (id) DO UPDATE SET " +
            "text = excluded.text, position = excluded.position, updated_at = excluded.updated_at, " +
            "deleted = excluded.deleted, dirty = excluded.dirty, " +
            "known = CASE WHEN excluded.known = 1 THEN 1 ELSE journal_prompts.known END " +
            "WHERE journal_prompts.text IS NOT excluded.text OR " +
            "journal_prompts.position IS NOT excluded.position OR " +
            "journal_prompts.updated_at IS NOT excluded.updated_at OR " +
            "journal_prompts.deleted IS NOT excluded.deleted OR " +
            "journal_prompts.dirty IS NOT excluded.dirty OR " +
            "(excluded.known = 1 AND journal_prompts.known IS NOT 1)"

    /** Reads all live custom prompts in display order (`position, text, id`). */
    public const val SELECT_LIVE: String =
        "SELECT id, text, position, updated_at, deleted FROM journal_prompts " +
            "WHERE deleted = 0 ORDER BY position, text, id"

    /** Removes every row from `journal_prompts` during a wipe. */
    public const val DELETE_ALL: String = "DELETE FROM journal_prompts"
}

/**
 * Database row shape for table `journal_prompts` (04 §3).
 */
public data class JournalPromptRow(
    /** Wire prompt ID. */
    val id: String,
    /** Prompt text. */
    val text: String,
    /** Display order position. */
    val position: Int = 0,
    /** Last-modified UTC timestamp in milliseconds. */
    val updatedAt: Long = 0,
    /** True when this row is a deletion marker. */
    val deleted: Boolean = false,
) {
    /** Factory helpers for [JournalPromptRow]. */
    public companion object {
        /** Builds a blanked deletion marker matching Flutter's `putJournalPrompt` shape. */
        public fun deletion(id: PromptId, updatedAt: Long): JournalPromptRow = JournalPromptRow(
            id = id.value,
            text = "",
            position = 0,
            updatedAt = updatedAt,
            deleted = true,
        )
    }
}

/**
 * Maps this [JournalPromptRow] to a live [JournalPrompt], or null when marked deleted (04 §4).
 */
public fun JournalPromptRow.toJournalPrompt(): JournalPrompt? {
    if (deleted) return null
    return JournalPrompt(
        id = PromptId(id),
        text = text,
        position = position,
        updatedAt = updatedAt,
    )
}

/**
 * Converts this live [JournalPrompt] into a [JournalPromptRow] for persistence.
 */
public fun JournalPrompt.toRow(): JournalPromptRow = JournalPromptRow(
    id = id.value,
    text = text,
    position = position,
    updatedAt = updatedAt,
    deleted = false,
)

/**
 * Write operations for the `journal_prompts` table, reachable only through [WriteTx].
 */
public class JournalPromptWriter internal constructor(
    private val cache: StatementCache,
    private val changes: ChangeSetBuilder,
    private val onStatement: () -> Unit,
) {
    /** Upserts [row], updating [ChangeSet.promptsChanged] only when SQLite modified a row. */
    public fun put(row: JournalPromptRow, dirty: Boolean, known: Boolean = false): Boolean {
        onStatement()
        cache.use(key = JournalPromptSql.UPSERT, prepare = { it.prepare(JournalPromptSql.UPSERT) }) { stmt ->
            bindJournalPromptUpsert(stmt, row, dirty, known)
            stmt.step()
        }
        val changed = cache.changes() > 0
        if (changed) {
            changes.markPromptsChanged()
        }
        return changed
    }

    /** Upserts live [prompt], updating [ChangeSet.promptsChanged] only when SQLite modified a row. */
    public fun put(prompt: JournalPrompt, dirty: Boolean, known: Boolean = false): Boolean =
        put(row = prompt.toRow(), dirty = dirty, known = known)
}

internal fun readLivePrompts(cache: StatementCache): List<JournalPrompt> =
    cache.use(key = JournalPromptSql.SELECT_LIVE, prepare = { it.prepare(JournalPromptSql.SELECT_LIVE) }) { stmt ->
        val out = ArrayList<JournalPrompt>()
        while (stmt.step()) {
            readJournalPromptRow(stmt).toJournalPrompt()?.let(out::add)
        }
        out.toList()
    }

private fun bindJournalPromptUpsert(stmt: SQLiteStatement, row: JournalPromptRow, dirty: Boolean, known: Boolean) {
    stmt.bindText(PARAM_ID, row.id)
    stmt.bindText(PARAM_TEXT, if (row.deleted) "" else row.text)
    stmt.bindInt(index = PARAM_POSITION, value = if (row.deleted) 0 else row.position)
    stmt.bindLong(PARAM_UPDATED_AT, row.updatedAt)
    stmt.bindBool(PARAM_DELETED, row.deleted)
    stmt.bindBool(PARAM_DIRTY, dirty)
    stmt.bindBool(PARAM_KNOWN, known)
}

internal fun readJournalPromptRow(stmt: SQLiteStatement): JournalPromptRow = JournalPromptRow(
    id = stmt.getText(COL_ID),
    text = stmt.getText(COL_TEXT),
    position = stmt.getInt(COL_POSITION),
    updatedAt = stmt.getLong(COL_UPDATED_AT),
    deleted = stmt.getInt(COL_DELETED) == 1,
)
