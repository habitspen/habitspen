package com.habitspen.core.database

import androidx.sqlite.SQLiteStatement
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.normalizeTags
import com.habitspen.core.model.parseWireDay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private const val COL_ID = 0
private const val COL_JOURNAL_ID = 1
private const val COL_DAY = 2
private const val COL_ENTRY_AT = 3
private const val COL_TITLE = 4
private const val COL_BODY = 5
private const val COL_MOOD = 6
private const val COL_TAGS = 7
private const val COL_HABIT_ID = 8
private const val COL_CATEGORY_ID = 9
private const val COL_PROMPT_TEXT = 10
private const val COL_SOURCE_LABEL = 11
private const val COL_UPDATED_AT = 12
private const val COL_DELETED = 13

private const val PARAM_ID = 1
private const val PARAM_DAY = 2
private const val PARAM_ENTRY_AT = 3
private const val PARAM_TITLE = 4
private const val PARAM_BODY = 5
private const val PARAM_JOURNAL_ID = 6
private const val PARAM_MOOD = 7
private const val PARAM_TAGS = 8
private const val PARAM_HABIT_ID = 9
private const val PARAM_CATEGORY_ID = 10
private const val PARAM_PROMPT_TEXT = 11
private const val PARAM_SOURCE_LABEL = 12
private const val PARAM_UPDATED_AT = 13
private const val PARAM_DELETED = 14
private const val PARAM_DIRTY = 15
private const val PARAM_KNOWN = 16

/**
 * SQL constants for the `journal_entries` table (04 §3, §4, HP14).
 */
public object JournalEntrySql {
    /** Flutter's conditional upsert for `journal_entries`. */
    public const val UPSERT: String =
        "INSERT INTO journal_entries (id, day, entry_at, title, body, journal_id, mood, tags, habit_id, " +
            "category_id, prompt_text, source_label, updated_at, deleted, dirty, known) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT (id) DO UPDATE SET " +
            "day = excluded.day, entry_at = excluded.entry_at, title = excluded.title, body = excluded.body, " +
            "journal_id = excluded.journal_id, mood = excluded.mood, tags = excluded.tags, " +
            "habit_id = excluded.habit_id, category_id = excluded.category_id, prompt_text = excluded.prompt_text, " +
            "source_label = excluded.source_label, updated_at = excluded.updated_at, deleted = excluded.deleted, " +
            "dirty = excluded.dirty, known = CASE WHEN excluded.known = 1 THEN 1 ELSE journal_entries.known END " +
            "WHERE journal_entries.day IS NOT excluded.day OR journal_entries.entry_at IS NOT excluded.entry_at OR " +
            "journal_entries.title IS NOT excluded.title OR journal_entries.body IS NOT excluded.body OR " +
            "journal_entries.journal_id IS NOT excluded.journal_id OR journal_entries.mood IS NOT excluded.mood OR " +
            "journal_entries.tags IS NOT excluded.tags OR journal_entries.habit_id IS NOT excluded.habit_id OR " +
            "journal_entries.category_id IS NOT excluded.category_id OR " +
            "journal_entries.prompt_text IS NOT excluded.prompt_text OR " +
            "journal_entries.source_label IS NOT excluded.source_label OR " +
            "journal_entries.updated_at IS NOT excluded.updated_at OR " +
            "journal_entries.deleted IS NOT excluded.deleted OR journal_entries.dirty IS NOT excluded.dirty OR " +
            "(excluded.known = 1 AND journal_entries.known IS NOT 1)"

    /** Reads one journal entry row by ID (including deleted rows). */
    public const val SELECT_ONE: String =
        "SELECT id, journal_id, day, entry_at, title, body, mood, tags, habit_id, category_id, " +
            "prompt_text, source_label, updated_at, deleted FROM journal_entries WHERE id = ?"

    /** Reads the IDs of the live journal entries linked to one habit. */
    public const val SELECT_LIVE_IDS_BY_HABIT: String =
        "SELECT id FROM journal_entries WHERE habit_id = ? AND deleted = 0"

    /** Reads the IDs of the live journal entries linked to one routine. */
    public const val SELECT_LIVE_IDS_BY_ROUTINE: String =
        "SELECT id FROM journal_entries WHERE category_id = ? AND deleted = 0"

    /**
     * Flutter's `deleteJournalEntries`: blanks every entry of a deleted journal without marking it
     * unsent, because the server removes them together with the journal.
     */
    public const val DELETE_OF_JOURNAL: String =
        "UPDATE journal_entries SET deleted = 1, title = '', body = '', mood = NULL, tags = '[]', habit_id = NULL, " +
            "category_id = NULL, prompt_text = '', source_label = '', journal_id = NULL, dirty = 0 " +
            "WHERE journal_id = ?"

    /** Removes every row from `journal_entries` during a wipe. */
    public const val DELETE_ALL: String = "DELETE FROM journal_entries"
}

/**
 * Database row shape for table `journal_entries` (04 §3).
 */
public data class JournalEntryRow(
    /** Wire journal entry ID. */
    val id: String,
    /** Owning journal ID, or null for legacy main-journal rows. */
    val journalId: String? = null,
    /** Wire calendar day (`YYYY-MM-DD`). */
    val day: String,
    /** Entry creation moment in UTC milliseconds. */
    val entryAt: Long,
    /** Optional entry title. */
    val title: String = "",
    /** Entry body text. */
    val body: String,
    /** Optional wire mood key. */
    val mood: String? = null,
    /** JSON string array of tags. */
    val tags: String = "[]",
    /** Optional linked habit ID. */
    val habitId: String? = null,
    /** Optional linked routine ID (`category_id`). */
    val categoryId: String? = null,
    /** Optional reflection prompt text. */
    val promptText: String = "",
    /** Optional AI source attribution. */
    val sourceLabel: String = "",
    /** Last-modified UTC timestamp in milliseconds. */
    val updatedAt: Long = 0,
    /** True when this row is a deletion marker. */
    val deleted: Boolean = false,
) {
    /** Factory helpers for [JournalEntryRow]. */
    public companion object {
        /** Builds a blanked deletion marker matching Flutter's `putJournalEntry` shape. */
        public fun deletion(id: JournalEntryId, day: LocalDate, entryAt: Instant, updatedAt: Long): JournalEntryRow =
            JournalEntryRow(
                id = id.value,
                journalId = null,
                day = day.toString(),
                entryAt = entryAt.toEpochMilli(),
                title = "",
                body = "",
                mood = null,
                tags = "[]",
                habitId = null,
                categoryId = null,
                promptText = "",
                sourceLabel = "",
                updatedAt = updatedAt,
                deleted = true,
            )
    }
}

/**
 * Maps this [JournalEntryRow] to a live [JournalEntry], or null when marked deleted.
 *
 * Per 04 §4, an impossible wire day (such as `2026-02-30` from a legacy CSV import) falls back
 * to the UTC calendar day of [JournalEntryRow.entryAt] so the person's text is never hidden.
 */
public fun JournalEntryRow.toJournalEntry(): JournalEntry? {
    if (deleted) return null
    val instant = Instant.ofEpochMilli(entryAt)
    val parsedDay = parseWireDay(day) ?: instant.atZone(ZoneOffset.UTC).toLocalDate()
    return JournalEntry(
        id = JournalEntryId(id),
        journalId = journalId?.takeIf { it.isNotEmpty() }?.let(::JournalId),
        day = parsedDay,
        entryAt = instant,
        body = body,
        title = title,
        mood = Mood.fromWire(mood),
        tags = normalizeTags(decodeStringListJson(tags)),
        link = JournalLink.fromWire(habitId = habitId, routineId = categoryId),
        promptText = promptText,
        sourceLabel = sourceLabel,
        updatedAt = updatedAt,
    )
}

/**
 * Converts this live [JournalEntry] into a [JournalEntryRow] for persistence.
 */
public fun JournalEntry.toRow(): JournalEntryRow {
    val habitId = (link as? JournalLink.ToHabit)?.habitId?.value
    val categoryId = (link as? JournalLink.ToRoutine)?.routineId?.value
    return JournalEntryRow(
        id = id.value,
        journalId = journalId?.value,
        day = day.toString(),
        entryAt = entryAt.toEpochMilli(),
        title = title,
        body = body,
        mood = mood?.wire,
        tags = encodeStringListJson(tags),
        habitId = habitId,
        categoryId = categoryId,
        promptText = promptText,
        sourceLabel = sourceLabel,
        updatedAt = updatedAt,
        deleted = false,
    )
}

/**
 * Write operations for the `journal_entries` table, reachable only through [WriteTx].
 */
public class JournalEntryWriter internal constructor(
    private val cache: StatementCache,
    private val changes: ChangeSetBuilder,
    private val onStatement: () -> Unit,
) {
    /** Upserts [row], updating [ChangeSet.journalEntriesChanged] only when SQLite modified a row. */
    public fun put(row: JournalEntryRow, dirty: Boolean, known: Boolean = false): Boolean {
        onStatement()
        cache.use(key = JournalEntrySql.UPSERT, prepare = { it.prepare(JournalEntrySql.UPSERT) }) { stmt ->
            bindJournalEntryUpsert(stmt, row, dirty = dirty, known = known)
            stmt.step()
        }
        val changed = cache.changes() > 0
        if (changed) {
            changes.markJournalEntriesChanged()
        }
        return changed
    }

    /** Upserts live [entry], updating [ChangeSet.journalEntriesChanged] only when SQLite modified a row. */
    public fun put(entry: JournalEntry, dirty: Boolean, known: Boolean = false): Boolean =
        put(row = entry.toRow(), dirty = dirty, known = known)

    /** Reads the stored row of [id], a deletion marker included. */
    public fun find(id: JournalEntryId): JournalEntryRow? = readJournalEntryRow(cache, id)

    /** Deletes every entry of [journalId] at once (`stage-c.md §3.2`). */
    public fun deleteAllOf(journalId: JournalId) {
        onStatement()
        val sql = JournalEntrySql.DELETE_OF_JOURNAL
        cache.use(key = sql, prepare = { it.prepare(JournalEntrySql.DELETE_OF_JOURNAL) }) { stmt ->
            stmt.bindText(1, journalId.value)
            stmt.step()
        }
        if (cache.changes() > 0) {
            changes.markJournalEntriesChanged()
        }
    }

    /** Reads the live journal entry rows linked to [habitId]. */
    public fun linkedTo(habitId: HabitId): List<JournalEntryRow> {
        val sql = JournalEntrySql.SELECT_LIVE_IDS_BY_HABIT
        val ids = cache.use(key = sql, prepare = { it.prepare(JournalEntrySql.SELECT_LIVE_IDS_BY_HABIT) }) {
            it.idsLinkedTo(habitId.value)
        }
        return rowsOf(ids)
    }

    /** Reads the live journal entry rows linked to [routineId]. */
    public fun linkedTo(routineId: RoutineId): List<JournalEntryRow> {
        val sql = JournalEntrySql.SELECT_LIVE_IDS_BY_ROUTINE
        val ids = cache.use(key = sql, prepare = { it.prepare(JournalEntrySql.SELECT_LIVE_IDS_BY_ROUTINE) }) {
            it.idsLinkedTo(routineId.value)
        }
        return rowsOf(ids)
    }

    private fun SQLiteStatement.idsLinkedTo(linkedId: String): List<String> {
        bindText(1, linkedId)
        return buildList { while (step()) add(getText(0)) }
    }

    private fun rowsOf(ids: List<String>): List<JournalEntryRow> =
        ids.mapNotNull { readJournalEntryRow(cache, JournalEntryId(it)) }
}

internal fun readJournalEntryRow(cache: StatementCache, id: JournalEntryId): JournalEntryRow? =
    cache.use(key = JournalEntrySql.SELECT_ONE, prepare = { it.prepare(JournalEntrySql.SELECT_ONE) }) { stmt ->
        stmt.bindText(PARAM_ID, id.value)
        if (stmt.step()) journalEntryRowOf(stmt) else null
    }

/** The row a statement stands on, its columns in [JournalEntrySql.SELECT_ONE]'s order. */
internal fun journalEntryRowOf(stmt: SQLiteStatement): JournalEntryRow = JournalEntryRow(
    id = stmt.getText(COL_ID),
    journalId = stmt.getNullableText(COL_JOURNAL_ID),
    day = stmt.getText(COL_DAY),
    entryAt = stmt.getLong(COL_ENTRY_AT),
    title = stmt.getText(COL_TITLE),
    body = stmt.getText(COL_BODY),
    mood = stmt.getNullableText(COL_MOOD),
    tags = stmt.getText(COL_TAGS),
    habitId = stmt.getNullableText(COL_HABIT_ID),
    categoryId = stmt.getNullableText(COL_CATEGORY_ID),
    promptText = stmt.getText(COL_PROMPT_TEXT),
    sourceLabel = stmt.getText(COL_SOURCE_LABEL),
    updatedAt = stmt.getLong(COL_UPDATED_AT),
    deleted = stmt.getInt(COL_DELETED) == 1,
)

private fun bindJournalEntryUpsert(stmt: SQLiteStatement, row: JournalEntryRow, dirty: Boolean, known: Boolean) {
    val effective = if (row.deleted) {
        JournalEntryRow(
            id = row.id,
            journalId = null,
            day = row.day,
            entryAt = row.entryAt,
            title = "",
            body = "",
            mood = null,
            tags = "[]",
            habitId = null,
            categoryId = null,
            promptText = "",
            sourceLabel = "",
            updatedAt = row.updatedAt,
            deleted = true,
        )
    } else {
        row
    }
    stmt.bindText(PARAM_ID, effective.id)
    stmt.bindText(PARAM_DAY, effective.day)
    stmt.bindLong(PARAM_ENTRY_AT, effective.entryAt)
    stmt.bindText(PARAM_TITLE, effective.title)
    stmt.bindText(PARAM_BODY, effective.body)
    stmt.bindNullableText(PARAM_JOURNAL_ID, effective.journalId)
    stmt.bindNullableText(PARAM_MOOD, effective.mood)
    stmt.bindText(PARAM_TAGS, effective.tags)
    stmt.bindNullableText(PARAM_HABIT_ID, effective.habitId)
    stmt.bindNullableText(PARAM_CATEGORY_ID, effective.categoryId)
    stmt.bindText(PARAM_PROMPT_TEXT, effective.promptText)
    stmt.bindText(PARAM_SOURCE_LABEL, effective.sourceLabel)
    stmt.bindLong(PARAM_UPDATED_AT, effective.updatedAt)
    stmt.bindBool(PARAM_DELETED, effective.deleted)
    stmt.bindBool(PARAM_DIRTY, dirty)
    stmt.bindBool(PARAM_KNOWN, known)
}
