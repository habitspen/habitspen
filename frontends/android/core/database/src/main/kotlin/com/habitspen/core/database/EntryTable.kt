package com.habitspen.core.database

import androidx.sqlite.SQLiteStatement
import com.habitspen.core.model.Entry
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.parseWireDay
import java.time.LocalDate

private const val MAX_ENTRY_VALUE = 100

private const val COL_HABIT_ID = 0
private const val COL_DAY = 1
private const val COL_VALUE = 2
private const val COL_NOTE = 3
private const val COL_UPDATED_AT = 4
private const val COL_DELETED = 5

private const val PARAM_HABIT_ID = 1
private const val PARAM_DAY = 2
private const val PARAM_VALUE = 3
private const val PARAM_NOTE = 4
private const val PARAM_UPDATED_AT = 5
private const val PARAM_DELETED = 6
private const val PARAM_DIRTY = 7
private const val PARAM_KNOWN = 8

/**
 * SQL constants for the `entries` table (04 §3, §4, HP14).
 */
public object EntrySql {
    /** Flutter's conditional upsert for `entries`. */
    public const val UPSERT: String =
        "INSERT INTO entries (habit_id, day, value, note, updated_at, deleted, dirty, known) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT (habit_id, day) DO UPDATE SET " +
            "value = excluded.value, note = excluded.note, updated_at = excluded.updated_at, " +
            "deleted = excluded.deleted, dirty = excluded.dirty, " +
            "known = CASE WHEN excluded.known = 1 THEN 1 ELSE entries.known END " +
            "WHERE entries.value IS NOT excluded.value OR entries.note IS NOT excluded.note OR " +
            "entries.updated_at IS NOT excluded.updated_at OR entries.deleted IS NOT excluded.deleted OR " +
            "entries.dirty IS NOT excluded.dirty OR (excluded.known = 1 AND entries.known IS NOT 1)"

    /** Reads all live entry values for snapshot loading (notes excluded, 04 §8.1). */
    public const val SELECT_LIVE_VALUES: String =
        "SELECT habit_id, day, value FROM entries WHERE deleted = 0"

    /** Reads all live entry values for one habit (used when >64 values change, 04 §8.2). */
    public const val SELECT_LIVE_VALUES_FOR_HABIT: String =
        "SELECT habit_id, day, value FROM entries WHERE deleted = 0 AND habit_id = ?"

    /** Reads one entry row with its note (including deleted rows). */
    public const val SELECT_ONE: String =
        "SELECT habit_id, day, value, note, updated_at, deleted FROM entries WHERE habit_id = ? AND day = ?"

    /** Reads habit IDs that have a non-empty entry note on a given calendar day. */
    public const val SELECT_HABITS_WITH_NOTE_ON_DAY: String =
        "SELECT habit_id FROM entries WHERE deleted = 0 AND day = ? AND note != ''"

    /** Reads all `(habit_id, day)` pairs that have a non-empty entry note (notes themselves are never loaded). */
    public const val SELECT_NOTED_ENTRIES: String =
        "SELECT habit_id, day FROM entries WHERE deleted = 0 AND note != ''"

    /**
     * Flutter's `deleteLog`: blanks a deleted habit's whole log without marking it unsent, because
     * the server removes it together with the habit.
     */
    public const val DELETE_LOG: String = "UPDATE entries SET deleted = 1, note = '', value = 0 WHERE habit_id = ?"

    /** Removes every row from `entries` during a wipe. */
    public const val DELETE_ALL: String = "DELETE FROM entries"
}

/**
 * Database row shape for table `entries` (04 §3).
 */
public data class EntryRow(
    /** Wire habit ID. */
    val habitId: String,
    /** Wire calendar day (`YYYY-MM-DD`). */
    val day: String,
    /** Logged value (`0..100`). */
    val value: Int,
    /** Optional entry note text. */
    val note: String = "",
    /** Last-modified UTC timestamp in milliseconds. */
    val updatedAt: Long = 0,
    /** True when this row is a deletion marker. */
    val deleted: Boolean = false,
) {
    /** Factory helpers for [EntryRow]. */
    public companion object {
        /** Builds a blanked deletion marker matching Flutter's `_blankDeleted` shape. */
        public fun deletion(habitId: HabitId, day: LocalDate, updatedAt: Long): EntryRow = EntryRow(
            habitId = habitId.value,
            day = day.toString(),
            value = 0,
            note = "",
            updatedAt = updatedAt,
            deleted = true,
        )
    }
}

/**
 * Lightweight value-only entry read used to build in-memory `HabitLog`s without loading notes (04 §8.1).
 */
public data class EntryValueRow(
    /** Owning habit ID. */
    val habitId: HabitId,
    /** Calendar day. */
    val day: LocalDate,
    /** Clamped logged value in `0..100`. */
    val value: Int,
)

/**
 * Maps this [EntryRow] to a live [Entry], or null when deleted or carrying an invalid date (04 §4).
 */
public fun EntryRow.toEntry(): Entry? {
    if (deleted) return null
    val parsedDay = parseWireDay(day) ?: return null
    return Entry(
        habitId = HabitId(habitId),
        day = parsedDay,
        value = value.coerceIn(minimumValue = 0, maximumValue = MAX_ENTRY_VALUE),
        note = note,
        updatedAt = updatedAt,
    )
}

/**
 * Converts this live [Entry] into an [EntryRow] for persistence.
 */
public fun Entry.toRow(): EntryRow = EntryRow(
    habitId = habitId.value,
    day = day.toString(),
    value = value,
    note = note,
    updatedAt = updatedAt,
    deleted = false,
)

/**
 * Write operations for the `entries` table, reachable only through [WriteTx].
 */
public class EntryWriter internal constructor(
    private val cache: StatementCache,
    private val changes: ChangeSetBuilder,
    private val onStatement: () -> Unit,
) {
    /**
     * Upserts [row] and records either a value change or a note-only change in [ChangeSet]
     * when SQLite reports `changes() > 0` (04 §4, §8.2, H10).
     */
    public fun put(row: EntryRow, dirty: Boolean, known: Boolean = false): Boolean {
        val existing = readEntryRow(cache = cache, habitId = row.habitId, day = row.day)
        onStatement()
        cache.use(key = EntrySql.UPSERT, prepare = { it.prepare(EntrySql.UPSERT) }) { stmt ->
            bindEntryUpsert(stmt, row, dirty, known)
            stmt.step()
        }
        val changed = cache.changes() > 0
        if (changed) {
            recordChange(existing, row)
        }
        return changed
    }

    /** Upserts live [entry], classifying value vs note-only changes in [ChangeSet]. */
    public fun put(entry: Entry, dirty: Boolean, known: Boolean = false): Boolean =
        put(row = entry.toRow(), dirty = dirty, known = known)

    /** Blanks every entry of [habitId] after the habit itself was deleted (`_blankDeleted`, TL-07). */
    public fun deleteLog(habitId: HabitId) {
        val days = readLiveEntryValuesForHabit(cache, habitId).items
        onStatement()
        cache.use(key = EntrySql.DELETE_LOG, prepare = { it.prepare(EntrySql.DELETE_LOG) }) { stmt ->
            stmt.bindText(1, habitId.value)
            stmt.step()
        }
        for (row in days) {
            changes.recordValueChange(EntryKey(habitId = habitId, day = row.day))
        }
        if (days.isNotEmpty()) {
            changes.entryNotesChanged = true
        }
    }

    /** Reads the stored row for [habitId] on [day] (including deletions), or null if absent. */
    public fun findRow(habitId: HabitId, day: LocalDate): EntryRow? =
        readEntryRow(cache = cache, habitId = habitId.value, day = day.toString())

    private fun recordChange(existing: EntryRow?, incoming: EntryRow) {
        val parsedDay = parseWireDay(incoming.day)
        if (parsedDay == null) {
            if ((existing?.deleted == false) != !incoming.deleted) changes.markReload()
            return
        }
        val key = EntryKey(habitId = HabitId(incoming.habitId), day = parsedDay)
        val oldLiveValue = existing?.takeIf { !it.deleted }?.value?.coerceIn(
            minimumValue = 0,
            maximumValue = MAX_ENTRY_VALUE,
        )
        val newLiveValue = incoming.takeIf { !it.deleted }?.value?.coerceIn(
            minimumValue = 0,
            maximumValue = MAX_ENTRY_VALUE,
        )
        val oldLiveNote = existing?.takeUnless { it.deleted }?.note.orEmpty()
        val newLiveNote = incoming.takeUnless { it.deleted }?.note.orEmpty()
        if (oldLiveNote != newLiveNote) changes.entryNotesChanged = true

        when {
            oldLiveValue != newLiveValue -> changes.recordValueChange(key)
            oldLiveNote != newLiveNote -> changes.recordNoteOnlyChange(key)
        }
    }
}

internal fun readEntryRow(cache: StatementCache, habitId: String, day: String): EntryRow? =
    cache.use(key = EntrySql.SELECT_ONE, prepare = { it.prepare(EntrySql.SELECT_ONE) }) { stmt ->
        stmt.bindText(PARAM_HABIT_ID, habitId)
        stmt.bindText(PARAM_DAY, day)
        if (stmt.step()) entryRowOf(stmt) else null
    }

/** The row a statement stands on, its columns in [EntrySql.SELECT_ONE]'s order. */
internal fun entryRowOf(stmt: SQLiteStatement): EntryRow = EntryRow(
    habitId = stmt.getText(COL_HABIT_ID),
    day = stmt.getText(COL_DAY),
    value = stmt.getInt(COL_VALUE),
    note = stmt.getText(COL_NOTE),
    updatedAt = stmt.getLong(COL_UPDATED_AT),
    deleted = stmt.getInt(COL_DELETED) == 1,
)

internal fun readLiveEntryValues(cache: StatementCache): LoadedRows<EntryValueRow> = cache.use(
    key = EntrySql.SELECT_LIVE_VALUES,
    prepare = { it.prepare(EntrySql.SELECT_LIVE_VALUES) },
) { stmt ->
    collectEntryValues(stmt)
}

internal fun readLiveEntryValuesForHabit(cache: StatementCache, habitId: HabitId): LoadedRows<EntryValueRow> =
    cache.use(
        key = EntrySql.SELECT_LIVE_VALUES_FOR_HABIT,
        prepare = { it.prepare(EntrySql.SELECT_LIVE_VALUES_FOR_HABIT) },
    ) { stmt ->
        stmt.bindText(1, habitId.value)
        collectEntryValues(stmt)
    }

internal fun readHabitsWithNoteOnDay(cache: StatementCache, day: LocalDate): Set<HabitId> = cache.use(
    key = EntrySql.SELECT_HABITS_WITH_NOTE_ON_DAY,
    prepare = { it.prepare(EntrySql.SELECT_HABITS_WITH_NOTE_ON_DAY) },
) { stmt ->
    stmt.bindText(1, day.toString())
    val out = LinkedHashSet<HabitId>()
    while (stmt.step()) {
        out.add(HabitId(stmt.getText(0)))
    }
    out.toSet()
}

internal fun readNotedEntries(cache: StatementCache): Map<LocalDate, Set<HabitId>> = cache.use(
    key = EntrySql.SELECT_NOTED_ENTRIES,
    prepare = { it.prepare(EntrySql.SELECT_NOTED_ENTRIES) },
) { stmt ->
    // One object a day and a habit, however many logs carry a note: a value class put into a set
    // is otherwise wrapped anew every time.
    val grouped = HashMap<String, HashSet<Any>>()
    val ids = HashMap<String, Any>()
    while (stmt.step()) {
        val rawId = stmt.getText(COL_HABIT_ID)
        grouped.getOrPut(stmt.getText(COL_DAY)) { HashSet() }.add(ids.getOrPut(rawId) { HabitId(rawId) })
    }
    notedByDay(grouped)
}

// Every element of [grouped] is a HabitId, kept as the one object made for it.
// Reason: the sets are only ever given HabitId values.
@Suppress("UNCHECKED_CAST")
private fun notedByDay(grouped: Map<String, Set<Any>>): Map<LocalDate, Set<HabitId>> {
    val out = HashMap<LocalDate, Set<HabitId>>(grouped.size)
    for ((day, habits) in grouped) {
        val parsed = parseWireDay(day) ?: continue
        out[parsed] = habits as Set<HabitId>
    }
    return out
}

private fun bindEntryUpsert(stmt: SQLiteStatement, row: EntryRow, dirty: Boolean, known: Boolean) {
    val value = if (row.deleted) 0 else row.value
    val note = if (row.deleted) "" else row.note
    stmt.bindText(PARAM_HABIT_ID, row.habitId)
    stmt.bindText(PARAM_DAY, row.day)
    stmt.bindInt(index = PARAM_VALUE, value = value)
    stmt.bindText(PARAM_NOTE, note)
    stmt.bindLong(PARAM_UPDATED_AT, row.updatedAt)
    stmt.bindBool(PARAM_DELETED, row.deleted)
    stmt.bindBool(PARAM_DIRTY, dirty)
    stmt.bindBool(PARAM_KNOWN, known)
}

private fun collectEntryValues(stmt: SQLiteStatement): LoadedRows<EntryValueRow> {
    val out = ArrayList<EntryValueRow>()
    val ids = HashMap<String, HabitId>()
    // One object a day, not one a row: a full phone holds 365,000 rows over a few thousand days.
    val days = HashMap<String, LocalDate>()
    var skipped = 0
    while (stmt.step()) {
        val dayText = stmt.getText(COL_DAY)
        val parsedDay = days[dayText] ?: parseWireDay(dayText)?.also { days[dayText] = it }
        if (parsedDay != null) {
            val rawId = stmt.getText(COL_HABIT_ID)
            out.add(
                EntryValueRow(
                    habitId = ids.getOrPut(rawId) { HabitId(rawId) },
                    day = parsedDay,
                    value = stmt.getInt(COL_VALUE).coerceIn(minimumValue = 0, maximumValue = MAX_ENTRY_VALUE),
                ),
            )
        } else {
            skipped++
        }
    }
    return LoadedRows(items = out, skippedRows = skipped)
}
