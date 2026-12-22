package com.habitspen.core.model

import java.time.LocalTime

/**
 * Scheduled time window for a [Routine]. When [end] is before [start], the routine runs past midnight.
 */
public data class RoutineTime(
    /** Start time of day (`HH:MM`). */
    val start: LocalTime,
    /** Optional end time of day (`HH:MM`); always null when there is no start time. */
    val end: LocalTime? = null,
) {
    /** Wire parsing for [RoutineTime]. */
    public companion object {
        /**
         * Parses wire [start] and [end] (`HH:MM`). Returns null (dropping [end]) when [start] is
         * missing or malformed, and drops [end] alone when malformed (03 §2.3).
         */
        public fun fromWire(start: String?, end: String?): RoutineTime? {
            val parsedStart = parseWireTime(start) ?: return null
            return RoutineTime(start = parsedStart, end = parseWireTime(end))
        }
    }
}

/**
 * A named, coloured Routine grouping habits by time of day (wire `categories`, 03 §2.2).
 */
public data class Routine(
    /** Unique Routine identifier. */
    val id: RoutineId,
    /** Trimmed Routine name (1..60 code points). */
    val name: String,
    /** Routine colour key (`GRAY` draws in the app accent). */
    val color: ColorKey = ColorKey.GRAY,
    /** Order position (`0..100_000`). */
    val position: Int = 0,
    /** Optional start (and optional end) time; null means "Any time". */
    val time: RoutineTime? = null,
    /** Optional routine icon (`AUTOMATIC` picks from [time]). */
    val icon: IconKey = IconKey.AUTOMATIC,
    /** Weekdays the reminder rings (`NONE` = muted). */
    val ringDays: WeekdayMask = WeekdayMask.EVERY_DAY,
    /** Reminder notification sound. */
    val sound: RoutineSound = RoutineSound.CHIME,
    /** Reminder notification vibration pattern. */
    val vibration: RoutineVibration = RoutineVibration.PULSE,
    /** Last-modified timestamp in UTC milliseconds. */
    val updatedAt: Long = 0,
)
