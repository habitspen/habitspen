package com.habitspen.core.model

import java.time.LocalDate
import java.time.LocalTime

private const val MAX_ENTRY_VALUE = 100

/**
 * From [start] onwards, a [Habit] is due on [weekdays].
 */
public data class ScheduleSegment(
    /** First day this segment applies. */
    val start: LocalDate,
    /** Bitmask of due weekdays (`1..127` for scheduled habits). */
    val weekdays: WeekdayMask,
)

/**
 * True when this schedule is empty or its segment start dates are strictly ascending.
 */
public fun List<ScheduleSegment>.isNormalizedSchedule(): Boolean {
    for (i in 1 until size) {
        if (!this[i - 1].start.isBefore(this[i].start)) return false
    }
    return true
}

/**
 * Sorts [raw] segments by [ScheduleSegment.start] ascending; when two segments share a start date,
 * the one listed last wins (matching the server's `HabitIn` rule, 03 §2.3).
 */
public fun normalizeSchedule(raw: List<ScheduleSegment>): List<ScheduleSegment> {
    if (raw.isEmpty()) return emptyList()
    val byStart = LinkedHashMap<LocalDate, ScheduleSegment>(raw.size)
    for (segment in raw) {
        byStart[segment.start] = segment
    }
    return byStart.values.sortedBy { it.start }
}

/**
 * Deduplicates non-empty routine IDs in [ids] preserving order, falling back to `[legacyFirst]`
 * when [ids] yields none and [legacyFirst] is non-empty (03 §2.3).
 */
public fun normalizeRoutineIds(ids: List<String>?, legacyFirst: String?): List<RoutineId> {
    val out = ArrayList<RoutineId>()
    val seen = HashSet<String>()
    if (ids != null) {
        for (raw in ids) {
            if (raw.isNotEmpty() && seen.add(raw)) {
                out.add(RoutineId(raw))
            }
        }
    }
    if (out.isEmpty() && !legacyFirst.isNullOrEmpty()) {
        out.add(RoutineId(legacyFirst))
    }
    return out.toList()
}

/**
 * Live habit record (03 §2.2). Deleted habits exist only as database rows and server DTOs.
 */
public data class Habit(
    /** Unique habit identifier. */
    val id: HabitId,
    /** Trimmed habit name (1..100 code points). */
    val name: String,
    /** Logging mode; fixed once created. */
    val kind: HabitKind,
    /** First day the habit can be due. */
    val startDate: LocalDate,
    /** Normalized schedule segments with strictly ascending starts; empty = every day from [startDate]. */
    val schedule: List<ScheduleSegment>,
    /** Ordered, distinct routine IDs (wire `category_ids`, with `category_id` = first). */
    val routineIds: List<RoutineId> = emptyList(),
    /** Optional Group ID; a Group that no longer exists reads as ungrouped. */
    val groupId: GroupId? = null,
    /** Optional habit description (up to 2,000 code points). */
    val description: String = "",
    /** Score weight: Low (1×), Medium (2×), or High (3×). */
    val importance: Importance = Importance.MEDIUM,
    /** Optional local reminder time. */
    val reminderTime: LocalTime? = null,
    /** Tile colour key (wire default `blue`). */
    val color: ColorKey = ColorKey.BLUE,
    /** Optional icon key (`AUTOMATIC` lets the app pick). */
    val icon: IconKey = IconKey.AUTOMATIC,
    /** Tile width on Today (`COMPACT` half width or `WIDE` full width). */
    val tileSize: TileSize = TileSize.COMPACT,
    /** Habit order position (`0..100_000`). */
    val position: Int = 0,
    /** First day the habit is no longer due; earlier history stays intact. */
    val archivedOn: LocalDate? = null,
    /** Last-modified timestamp in UTC milliseconds. */
    val updatedAt: Long = 0,
) {
    init {
        require(schedule.isNormalizedSchedule()) { "Habit schedule must have strictly ascending start dates" }
        require(routineIds.distinct().size == routineIds.size) { "Habit routineIds must be distinct" }
    }

    /** True when the habit has been archived. */
    public val isArchived: Boolean
        get() = archivedOn != null

    /** The weekdays the habit is currently due on. */
    public val currentWeekdays: WeekdayMask
        get() = schedule.lastOrNull()?.weekdays ?: WeekdayMask.EVERY_DAY
}

/**
 * A named, collapsible Group organising habits on Tiles and Today (03 §2.2, G5).
 */
public data class Group(
    /** Unique Group identifier. */
    val id: GroupId,
    /** Group name (trimmed, up to 40 code points locally / 60 from sync). */
    val name: String,
    /** Group order position (`0..100_000`). */
    val position: Int = 0,
    /** Last-modified timestamp in UTC milliseconds. */
    val updatedAt: Long = 0,
)

/**
 * What was logged for one [Habit] on one calendar [day] (03 §2.2).
 */
public data class Entry(
    /** Habit this log belongs to. */
    val habitId: HabitId,
    /** Calendar day of the log. */
    val day: LocalDate,
    /** Logged value in `0..100` (check-off and avoid store only `0` or `100`). */
    val value: Int,
    /** Optional entry note (up to 5,000 code points). */
    val note: String = "",
    /** Last-modified timestamp in UTC milliseconds. */
    val updatedAt: Long = 0,
) {
    init {
        require(value in 0..MAX_ENTRY_VALUE) { "Entry value must be in 0..100, was $value" }
    }
}

/**
 * Free-form note attached to a calendar [day] (03 §2.2). Empty notes are stored as deletions.
 */
public data class DayNote(
    /** Calendar day of the note. */
    val day: LocalDate,
    /** Non-empty trimmed note text. */
    val note: String,
    /** Last-modified timestamp in UTC milliseconds. */
    val updatedAt: Long = 0,
)
