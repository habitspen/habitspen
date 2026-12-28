package com.habitspen.core.database

import androidx.sqlite.SQLiteStatement
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.normalizeRoutineIds
import com.habitspen.core.model.parseWireDay
import com.habitspen.core.model.parseWireTime
import com.habitspen.core.model.toWireTime
import java.time.LocalDate

private const val COL_ID = 0
private const val COL_CATEGORY_ID = 1
private const val COL_CATEGORY_IDS = 2
private const val COL_GROUP_ID = 3
private const val COL_NAME = 4
private const val COL_DESCRIPTION = 5
private const val COL_KIND = 6
private const val COL_WEIGHT = 7
private const val COL_SCHEDULE = 8
private const val COL_REMINDER_TIME = 9
private const val COL_COLOR = 10
private const val COL_ICON = 11
private const val COL_TILE_SIZE = 12
private const val COL_POSITION = 13
private const val COL_START_DATE = 14
private const val COL_ARCHIVED_ON = 15
private const val COL_UPDATED_AT = 16
private const val COL_DELETED = 17

private const val PARAM_ID = 1
private const val PARAM_CATEGORY_ID = 2
private const val PARAM_CATEGORY_IDS = 3
private const val PARAM_GROUP_ID = 4
private const val PARAM_NAME = 5
private const val PARAM_DESCRIPTION = 6
private const val PARAM_KIND = 7
private const val PARAM_WEIGHT = 8
private const val PARAM_SCHEDULE = 9
private const val PARAM_REMINDER_TIME = 10
private const val PARAM_COLOR = 11
private const val PARAM_ICON = 12
private const val PARAM_TILE_SIZE = 13
private const val PARAM_POSITION = 14
private const val PARAM_START_DATE = 15
private const val PARAM_ARCHIVED_ON = 16
private const val PARAM_UPDATED_AT = 17
private const val PARAM_DELETED = 18
private const val PARAM_DIRTY = 19
private const val PARAM_KNOWN = 20

/**
 * SQL constants for the `habits` table (04 §3, §4, HP14).
 */
public object HabitSql {
    /** Flutter's conditional upsert for `habits`. */
    public const val UPSERT: String =
        "INSERT INTO habits (id, category_id, category_ids, group_id, name, description, kind, weight, schedule, " +
            "reminder_time, color, icon, tile_size, position, start_date, archived_on, updated_at, deleted, " +
            "dirty, known) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT (id) DO UPDATE SET " +
            "category_id = excluded.category_id, category_ids = excluded.category_ids, " +
            "group_id = excluded.group_id, " +
            "name = excluded.name, description = excluded.description, kind = excluded.kind, " +
            "weight = excluded.weight, " +
            "schedule = excluded.schedule, reminder_time = excluded.reminder_time, color = excluded.color, " +
            "icon = excluded.icon, tile_size = excluded.tile_size, position = excluded.position, " +
            "start_date = excluded.start_date, archived_on = excluded.archived_on, updated_at = excluded.updated_at, " +
            "deleted = excluded.deleted, dirty = excluded.dirty, " +
            "known = CASE WHEN excluded.known = 1 THEN 1 ELSE habits.known END " +
            "WHERE habits.category_id IS NOT excluded.category_id OR " +
            "habits.category_ids IS NOT excluded.category_ids OR habits.group_id IS NOT excluded.group_id OR " +
            "habits.name IS NOT excluded.name OR habits.description IS NOT excluded.description OR " +
            "habits.kind IS NOT excluded.kind OR habits.weight IS NOT excluded.weight OR " +
            "habits.schedule IS NOT excluded.schedule OR habits.reminder_time IS NOT excluded.reminder_time OR " +
            "habits.color IS NOT excluded.color OR habits.icon IS NOT excluded.icon OR " +
            "habits.tile_size IS NOT excluded.tile_size OR habits.position IS NOT excluded.position OR " +
            "habits.start_date IS NOT excluded.start_date OR habits.archived_on IS NOT excluded.archived_on OR " +
            "habits.updated_at IS NOT excluded.updated_at OR habits.deleted IS NOT excluded.deleted OR " +
            "habits.dirty IS NOT excluded.dirty OR (excluded.known = 1 AND habits.known IS NOT 1)"

    /** Reads all live habits (including archived) in Habit order (`position, name, id`). */
    public const val SELECT_LIVE: String =
        "SELECT id, category_id, category_ids, group_id, name, description, kind, weight, schedule, " +
            "reminder_time, color, icon, tile_size, position, start_date, archived_on, updated_at, deleted " +
            "FROM habits WHERE deleted = 0 ORDER BY position, name, id"

    /** Reads a single habit row by ID (including deletion markers). */
    public const val SELECT_BY_ID: String =
        "SELECT id, category_id, category_ids, group_id, name, description, kind, weight, schedule, " +
            "reminder_time, color, icon, tile_size, position, start_date, archived_on, updated_at, deleted " +
            "FROM habits WHERE id = ?"

    /** Removes every row from `habits` during a wipe. */
    public const val DELETE_ALL: String = "DELETE FROM habits"
}

/**
 * Database row shape for table `habits` (04 §3).
 */
public data class HabitRow(
    /** Wire habit ID. */
    val id: String,
    /** Legacy first routine ID (`category_id`). */
    val categoryId: String? = null,
    /** JSON list of routine IDs (`category_ids`). */
    val categoryIds: String = "[]",
    /** Optional Group ID. */
    val groupId: String? = null,
    /** Habit name. */
    val name: String,
    /** Habit description. */
    val description: String = "",
    /** Wire habit kind (`check`, `percent`, `avoid`). */
    val kind: String = HabitKind.CHECK.wire,
    /** Wire importance weight (`1`, `2`, `3`). */
    val weight: Int = Importance.MEDIUM.wire,
    /** JSON list of schedule segments. */
    val schedule: String = "[]",
    /** Optional reminder time (`HH:MM`). */
    val reminderTime: String? = null,
    /** Wire colour key. */
    val color: String = ColorKey.BLUE.wire,
    /** Wire habit icon key. */
    val icon: String = "",
    /** Wire tile size (`compact`, `wide`). */
    val tileSize: String = TileSize.COMPACT.wire,
    /** Habit order position. */
    val position: Int = 0,
    /** Wire start date (`YYYY-MM-DD`). */
    val startDate: String,
    /** Optional wire archive date (`YYYY-MM-DD`). */
    val archivedOn: String? = null,
    /** Last-modified UTC timestamp in milliseconds. */
    val updatedAt: Long = 0,
    /** True when this row is a deletion marker. */
    val deleted: Boolean = false,
) {
    /** Factory helpers for [HabitRow]. */
    public companion object {
        /**
         * Builds a deletion marker as Flutter's `Habit.deletion` does: it keeps the ID, the [kind] and
         * the start, nothing else. The server refuses a deletion with another kind.
         */
        public fun deletion(id: HabitId, kind: HabitKind, startDate: LocalDate, updatedAt: Long): HabitRow = HabitRow(
            id = id.value,
            categoryId = null,
            categoryIds = "[]",
            groupId = null,
            name = "",
            description = "",
            kind = kind.wire,
            weight = Importance.MEDIUM.wire,
            schedule = encodeScheduleJson(listOf(ScheduleSegment(startDate, WeekdayMask.EVERY_DAY))),
            reminderTime = null,
            color = ColorKey.BLUE.wire,
            icon = "",
            tileSize = TileSize.COMPACT.wire,
            position = 0,
            startDate = startDate.toString(),
            archivedOn = null,
            updatedAt = updatedAt,
            deleted = true,
        )
    }
}

/**
 * Maps this [HabitRow] to a live [Habit], or null when deleted or carrying an invalid date (04 §4).
 */
public fun HabitRow.toHabit(): Habit? {
    if (deleted) return null
    val parsedStart = parseWireDay(startDate) ?: return null
    val parsedArchived = if (archivedOn == null) {
        null
    } else {
        parseWireDay(archivedOn) ?: return null
    }
    val routineIds = normalizeRoutineIds(decodeStringListJson(categoryIds), categoryId)
    return Habit(
        id = HabitId(id),
        name = name,
        kind = HabitKind.fromWire(kind),
        startDate = parsedStart,
        schedule = decodeScheduleJson(schedule),
        routineIds = routineIds,
        groupId = groupId?.takeIf { it.isNotEmpty() }?.let(::GroupId),
        description = description,
        importance = Importance.fromWire(weight),
        reminderTime = parseWireTime(reminderTime),
        color = ColorKey.fromWire(color, fallback = ColorKey.BLUE),
        icon = IconKey(icon),
        tileSize = TileSize.fromWire(tileSize),
        position = position,
        archivedOn = parsedArchived,
        updatedAt = updatedAt,
    )
}

/**
 * Converts this live [Habit] into a [HabitRow] for persistence.
 */
public fun Habit.toRow(): HabitRow = HabitRow(
    id = id.value,
    categoryId = routineIds.firstOrNull()?.value,
    categoryIds = encodeStringListJson(routineIds.map { it.value }),
    groupId = groupId?.value,
    name = name,
    description = description,
    kind = kind.wire,
    weight = importance.wire,
    schedule = encodeScheduleJson(schedule),
    reminderTime = reminderTime?.toWireTime(),
    color = color.wire,
    icon = icon.wire,
    tileSize = tileSize.wire,
    position = position,
    startDate = startDate.toString(),
    archivedOn = archivedOn?.toString(),
    updatedAt = updatedAt,
    deleted = false,
)

/**
 * Write operations for the `habits` table, reachable only through [WriteTx].
 */
public class HabitWriter internal constructor(
    private val cache: StatementCache,
    private val changes: ChangeSetBuilder,
    private val onStatement: () -> Unit,
) {
    /** Upserts [row], updating [ChangeSet.habitsChanged] only when SQLite modified a row. */
    public fun put(row: HabitRow, dirty: Boolean, known: Boolean = false): Boolean {
        onStatement()
        cache.use(key = HabitSql.UPSERT, prepare = { it.prepare(HabitSql.UPSERT) }) { stmt ->
            bindHabitUpsert(stmt, row, dirty = dirty, known = known)
            stmt.step()
        }
        val changed = cache.changes() > 0
        if (changed) {
            changes.markHabitsChanged()
        }
        return changed
    }

    /** Upserts live [habit], updating [ChangeSet.habitsChanged] only when SQLite modified a row. */
    public fun put(habit: Habit, dirty: Boolean, known: Boolean = false): Boolean =
        put(row = habit.toRow(), dirty = dirty, known = known)

    /** Reads the stored row for [id] (including deleted rows), or null if absent. */
    public fun findRow(id: HabitId): HabitRow? = readHabitRowById(cache, id)
}

internal fun readLiveHabits(cache: StatementCache): LoadedRows<Habit> =
    cache.use(key = HabitSql.SELECT_LIVE, prepare = { it.prepare(HabitSql.SELECT_LIVE) }) { stmt ->
        val out = ArrayList<Habit>()
        val routineIds = HashMap<RoutineId, RoutineId>()
        var skipped = 0
        while (stmt.step()) {
            val habit = habitRowOf(stmt).toHabit()
            if (habit != null) {
                out.add(habit.copy(routineIds = routineIds.keptOnce(habit.routineIds)))
            } else {
                skipped++
            }
        }
        LoadedRows(items = out.toList(), skippedRows = skipped)
    }

/**
 * [items] with one object for all that are equal: 1,024 habits in 128 Routines each would otherwise
 * hold 131,072 copies of 128 IDs. Generic, so that the object a value class is wrapped in is shared too.
 */
private fun <T : Any> HashMap<T, T>.keptOnce(items: List<T>): List<T> = items.map { item -> getOrPut(item) { item } }

internal fun readHabitRowById(cache: StatementCache, id: HabitId): HabitRow? =
    cache.use(key = HabitSql.SELECT_BY_ID, prepare = { it.prepare(HabitSql.SELECT_BY_ID) }) { stmt ->
        stmt.bindText(1, id.value)
        if (stmt.step()) habitRowOf(stmt) else null
    }

/** The row a statement stands on, its columns in [HabitSql.SELECT_LIVE]'s order. */
internal fun habitRowOf(stmt: SQLiteStatement): HabitRow = HabitRow(
    id = stmt.getText(COL_ID),
    categoryId = stmt.getNullableText(COL_CATEGORY_ID),
    categoryIds = stmt.getText(COL_CATEGORY_IDS),
    groupId = stmt.getNullableText(COL_GROUP_ID),
    name = stmt.getText(COL_NAME),
    description = stmt.getText(COL_DESCRIPTION),
    kind = stmt.getText(COL_KIND),
    weight = stmt.getInt(COL_WEIGHT),
    schedule = stmt.getText(COL_SCHEDULE),
    reminderTime = stmt.getNullableText(COL_REMINDER_TIME),
    color = stmt.getText(COL_COLOR),
    icon = stmt.getText(COL_ICON),
    tileSize = stmt.getText(COL_TILE_SIZE),
    position = stmt.getInt(COL_POSITION),
    startDate = stmt.getText(COL_START_DATE),
    archivedOn = stmt.getNullableText(COL_ARCHIVED_ON),
    updatedAt = stmt.getLong(COL_UPDATED_AT),
    deleted = stmt.getInt(COL_DELETED) == 1,
)

private fun bindHabitUpsert(stmt: SQLiteStatement, row: HabitRow, dirty: Boolean, known: Boolean) {
    val ids = if (row.deleted) {
        emptyList()
    } else {
        normalizeRoutineIds(decodeStringListJson(row.categoryIds), row.categoryId).map { it.value }
    }
    stmt.bindText(PARAM_ID, row.id)
    stmt.bindNullableText(PARAM_CATEGORY_ID, ids.firstOrNull())
    stmt.bindText(PARAM_CATEGORY_IDS, encodeStringListJson(ids))
    stmt.bindNullableText(PARAM_GROUP_ID, if (row.deleted) null else row.groupId)
    stmt.bindText(PARAM_NAME, row.name)
    stmt.bindText(PARAM_DESCRIPTION, row.description)
    stmt.bindText(PARAM_KIND, row.kind)
    stmt.bindInt(index = PARAM_WEIGHT, value = row.weight)
    stmt.bindText(PARAM_SCHEDULE, row.schedule)
    stmt.bindNullableText(PARAM_REMINDER_TIME, row.reminderTime)
    stmt.bindText(PARAM_COLOR, row.color)
    stmt.bindText(PARAM_ICON, if (row.deleted) "" else row.icon)
    stmt.bindText(PARAM_TILE_SIZE, if (row.deleted) TileSize.COMPACT.wire else TileSize.fromWire(row.tileSize).wire)
    stmt.bindInt(index = PARAM_POSITION, value = row.position)
    stmt.bindText(PARAM_START_DATE, row.startDate)
    stmt.bindNullableText(PARAM_ARCHIVED_ON, row.archivedOn)
    stmt.bindLong(PARAM_UPDATED_AT, row.updatedAt)
    stmt.bindBool(PARAM_DELETED, row.deleted)
    stmt.bindBool(PARAM_DIRTY, dirty)
    stmt.bindBool(PARAM_KNOWN, known)
}
