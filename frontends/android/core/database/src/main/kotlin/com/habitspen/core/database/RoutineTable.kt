package com.habitspen.core.database

import androidx.sqlite.SQLiteStatement
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.toWireTime

private const val COL_ID = 0
private const val COL_NAME = 1
private const val COL_COLOR = 2
private const val COL_POSITION = 3
private const val COL_START_TIME = 4
private const val COL_END_TIME = 5
private const val COL_ICON = 6
private const val COL_WEEKDAYS = 7
private const val COL_SOUND = 8
private const val COL_VIBRATION = 9
private const val COL_UPDATED_AT = 10
private const val COL_DELETED = 11

private const val PARAM_ID = 1
private const val PARAM_NAME = 2
private const val PARAM_COLOR = 3
private const val PARAM_POSITION = 4
private const val PARAM_START_TIME = 5
private const val PARAM_END_TIME = 6
private const val PARAM_ICON = 7
private const val PARAM_WEEKDAYS = 8
private const val PARAM_SOUND = 9
private const val PARAM_VIBRATION = 10
private const val PARAM_UPDATED_AT = 11
private const val PARAM_DELETED = 12
private const val PARAM_DIRTY = 13
private const val PARAM_KNOWN = 14

/**
 * SQL constants for the `categories` (Routines) table (04 §3, §4, HP14).
 */
public object RoutineSql {
    /** Flutter's conditional upsert for `categories`. */
    public const val UPSERT: String =
        "INSERT INTO categories (id, name, color, position, start_time, end_time, icon, weekdays, sound, " +
            "vibration, updated_at, deleted, dirty, known) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT (id) DO UPDATE SET " +
            "name = excluded.name, color = excluded.color, position = excluded.position, " +
            "start_time = excluded.start_time, end_time = excluded.end_time, icon = excluded.icon, " +
            "weekdays = excluded.weekdays, sound = excluded.sound, vibration = excluded.vibration, " +
            "updated_at = excluded.updated_at, deleted = excluded.deleted, dirty = excluded.dirty, " +
            "known = CASE WHEN excluded.known = 1 THEN 1 ELSE categories.known END " +
            "WHERE categories.name IS NOT excluded.name OR categories.color IS NOT excluded.color OR " +
            "categories.position IS NOT excluded.position OR categories.start_time IS NOT excluded.start_time OR " +
            "categories.end_time IS NOT excluded.end_time OR categories.icon IS NOT excluded.icon OR " +
            "categories.weekdays IS NOT excluded.weekdays OR categories.sound IS NOT excluded.sound OR " +
            "categories.vibration IS NOT excluded.vibration OR categories.updated_at IS NOT excluded.updated_at OR " +
            "categories.deleted IS NOT excluded.deleted OR categories.dirty IS NOT excluded.dirty OR " +
            "(excluded.known = 1 AND categories.known IS NOT 1)"

    /** Reads all live routines in display order (`position, name, id`). */
    public const val SELECT_LIVE: String =
        "SELECT id, name, color, position, start_time, end_time, icon, weekdays, sound, vibration, " +
            "updated_at, deleted FROM categories WHERE deleted = 0 ORDER BY position, name, id"

    /** Removes every row from `categories` during a wipe. */
    public const val DELETE_ALL: String = "DELETE FROM categories"
}

/**
 * Database row shape for table `categories` (Routines, 04 §3).
 */
public data class RoutineRow(
    /** Wire routine ID. */
    val id: String,
    /** Routine name. */
    val name: String,
    /** Wire colour key. */
    val color: String,
    /** Display order position. */
    val position: Int,
    /** Optional start time (`HH:MM`). */
    val startTime: String? = null,
    /** Optional end time (`HH:MM`). */
    val endTime: String? = null,
    /** Wire routine icon key. */
    val icon: String = "",
    /** 7-bit reminder weekday mask (`0..127`). */
    val weekdays: Int = WeekdayMask.EVERY_DAY.bits,
    /** Wire reminder sound name. */
    val sound: String = RoutineSound.CHIME.wire,
    /** Wire reminder vibration name. */
    val vibration: String = RoutineVibration.PULSE.wire,
    /** Last-modified UTC timestamp in milliseconds. */
    val updatedAt: Long = 0,
    /** True when this row is a deletion marker. */
    val deleted: Boolean = false,
) {
    /** Factory helpers for [RoutineRow]. */
    public companion object {
        /** Builds a blanked deletion marker matching Flutter's `_blankDeleted` shape. */
        public fun deletion(id: RoutineId, updatedAt: Long): RoutineRow = RoutineRow(
            id = id.value,
            name = "",
            color = ColorKey.GRAY.wire,
            position = 0,
            startTime = null,
            endTime = null,
            icon = "",
            weekdays = WeekdayMask.EVERY_DAY.bits,
            sound = RoutineSound.CHIME.wire,
            vibration = RoutineVibration.PULSE.wire,
            updatedAt = updatedAt,
            deleted = true,
        )
    }
}

/**
 * Maps this [RoutineRow] to a live [Routine], or null when marked deleted (04 §4).
 */
public fun RoutineRow.toRoutine(): Routine? {
    if (deleted) return null
    return Routine(
        id = RoutineId(id),
        name = name,
        color = ColorKey.fromWire(color, fallback = ColorKey.GRAY),
        position = position,
        time = RoutineTime.fromWire(start = startTime, end = endTime),
        icon = IconKey.routineFromWire(icon),
        ringDays = WeekdayMask.ringDaysFromWire(weekdays),
        sound = RoutineSound.fromWire(sound),
        vibration = RoutineVibration.fromWire(vibration),
        updatedAt = updatedAt,
    )
}

/**
 * Converts this live [Routine] into a [RoutineRow] for persistence.
 */
public fun Routine.toRow(): RoutineRow = RoutineRow(
    id = id.value,
    name = name,
    color = color.wire,
    position = position,
    startTime = time?.start?.toWireTime(),
    endTime = time?.end?.toWireTime(),
    icon = icon.wire,
    weekdays = ringDays.bits,
    sound = sound.wire,
    vibration = vibration.wire,
    updatedAt = updatedAt,
    deleted = false,
)

/**
 * Write operations for the `categories` (Routines) table, reachable only through [WriteTx].
 */
public class RoutineWriter internal constructor(
    private val cache: StatementCache,
    private val changes: ChangeSetBuilder,
    private val onStatement: () -> Unit,
) {
    /** Upserts [row], updating [ChangeSet.routinesChanged] only when SQLite modified a row. */
    public fun put(row: RoutineRow, dirty: Boolean, known: Boolean = false): Boolean {
        onStatement()
        cache.use(key = RoutineSql.UPSERT, prepare = { it.prepare(RoutineSql.UPSERT) }) { stmt ->
            bindRoutineUpsert(stmt, row, dirty = dirty, known = known)
            stmt.step()
        }
        val changed = cache.changes() > 0
        if (changed) {
            changes.markRoutinesChanged()
        }
        return changed
    }

    /** Upserts live [routine], updating [ChangeSet.routinesChanged] only when SQLite modified a row. */
    public fun put(routine: Routine, dirty: Boolean, known: Boolean = false): Boolean =
        put(row = routine.toRow(), dirty = dirty, known = known)
}

internal fun readLiveRoutines(cache: StatementCache): List<Routine> =
    cache.use(key = RoutineSql.SELECT_LIVE, prepare = { it.prepare(RoutineSql.SELECT_LIVE) }) { stmt ->
        val out = ArrayList<Routine>()
        while (stmt.step()) {
            readRoutineRow(stmt).toRoutine()?.let(out::add)
        }
        out.toList()
    }

internal fun readRoutineRow(stmt: SQLiteStatement): RoutineRow = RoutineRow(
    id = stmt.getText(COL_ID),
    name = stmt.getText(COL_NAME),
    color = stmt.getText(COL_COLOR),
    position = stmt.getInt(COL_POSITION),
    startTime = stmt.getNullableText(COL_START_TIME),
    endTime = stmt.getNullableText(COL_END_TIME),
    icon = stmt.getText(COL_ICON),
    weekdays = stmt.getInt(COL_WEEKDAYS),
    sound = stmt.getText(COL_SOUND),
    vibration = stmt.getText(COL_VIBRATION),
    updatedAt = stmt.getLong(COL_UPDATED_AT),
    deleted = stmt.getInt(COL_DELETED) == 1,
)

private fun bindRoutineUpsert(stmt: SQLiteStatement, row: RoutineRow, dirty: Boolean, known: Boolean) {
    val effective = normalizeRoutineForWrite(row)
    stmt.bindText(PARAM_ID, effective.id)
    stmt.bindText(PARAM_NAME, effective.name)
    stmt.bindText(PARAM_COLOR, effective.color)
    stmt.bindInt(index = PARAM_POSITION, value = effective.position)
    stmt.bindNullableText(PARAM_START_TIME, effective.startTime)
    stmt.bindNullableText(PARAM_END_TIME, effective.endTime)
    stmt.bindText(PARAM_ICON, effective.icon)
    stmt.bindInt(index = PARAM_WEEKDAYS, value = effective.weekdays)
    stmt.bindText(PARAM_SOUND, effective.sound)
    stmt.bindText(PARAM_VIBRATION, effective.vibration)
    stmt.bindLong(PARAM_UPDATED_AT, effective.updatedAt)
    stmt.bindBool(PARAM_DELETED, effective.deleted)
    stmt.bindBool(PARAM_DIRTY, dirty)
    stmt.bindBool(PARAM_KNOWN, known)
}

private fun normalizeRoutineForWrite(row: RoutineRow): RoutineRow {
    if (row.deleted) {
        return row.copy(
            startTime = null,
            endTime = null,
            icon = "",
            weekdays = WeekdayMask.EVERY_DAY.bits,
            sound = RoutineSound.CHIME.wire,
            vibration = RoutineVibration.PULSE.wire,
        )
    }
    return row.copy(
        endTime = if (row.startTime == null) null else row.endTime,
        icon = IconKey.routineFromWire(row.icon).wire,
        weekdays = WeekdayMask.ringDaysFromWire(row.weekdays).bits,
        sound = RoutineSound.fromWire(row.sound).wire,
        vibration = RoutineVibration.fromWire(row.vibration).wire,
    )
}
