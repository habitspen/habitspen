package com.habitspen.core.model

import java.time.Clock
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private const val FIRST_YEAR = 2000
private const val LAST_YEAR = 2100
private const val DECEMBER = 12
private const val LAST_DAY_OF_DECEMBER = 31
private const val MINUTES_PER_HOUR = 60
private const val WIRE_DAY_YEAR_END = 4
private const val WIRE_DAY_MONTH_START = 5
private const val WIRE_DAY_MONTH_END = 7
private const val WIRE_DAY_DAY_START = 8
private const val WIRE_DAY_DAY_END = 10
private const val WIRE_TIME_MINUTE_START = 3
private const val WIRE_TIME_MINUTE_END = 5
private const val TWO_DIGIT_THRESHOLD = 10

private val WIRE_DAY_REGEX: Regex = Regex("""^\d{4}-\d{2}-\d{2}$""")
private val WIRE_TIME_REGEX: Regex = Regex("""^([01]\d|2[0-3]):[0-5]\d$""")

/** Earliest calendar day accepted by Habits Pen (`2000-01-01`). */
public val FIRST_DAY: LocalDate = LocalDate.of(FIRST_YEAR, 1, 1)

/** Latest calendar day accepted by Habits Pen (`2100-12-31`). */
public val LAST_DAY: LocalDate = LocalDate.of(LAST_YEAR, DECEMBER, LAST_DAY_OF_DECEMBER)

/** True when this date lies within [[FIRST_DAY], [LAST_DAY]] inclusive. */
public fun LocalDate.isInDayBounds(): Boolean = !isBefore(FIRST_DAY) && !isAfter(LAST_DAY)

/** Monday = 0 … Sunday = 6, matching the bit index of [WeekdayMask]. */
public val LocalDate.weekdayIndex: Int
    get() = dayOfWeek.ordinal

/** Whole minutes elapsed since midnight (`0..1439`). */
public val LocalTime.minuteOfDay: Int
    get() = hour * MINUTES_PER_HOUR + minute

/**
 * Parses a wire day string (`YYYY-MM-DD`) into a real [LocalDate], or null if malformed
 * or not a valid calendar date.
 */
public fun parseWireDay(raw: String?): LocalDate? {
    if (raw == null || !WIRE_DAY_REGEX.matches(raw)) return null
    val year = raw.substring(startIndex = 0, endIndex = WIRE_DAY_YEAR_END).toInt()
    val month = raw.substring(startIndex = WIRE_DAY_MONTH_START, endIndex = WIRE_DAY_MONTH_END).toInt()
    val day = raw.substring(startIndex = WIRE_DAY_DAY_START, endIndex = WIRE_DAY_DAY_END).toInt()
    return try {
        LocalDate.of(year, month, day)
    } catch (_: DateTimeException) {
        null
    }
}

/**
 * Parses a wire 24-hour clock time (`HH:MM`) into a whole-minute [LocalTime], or null if invalid.
 */
public fun parseWireTime(raw: String?): LocalTime? {
    if (raw == null || !WIRE_TIME_REGEX.matches(raw)) return null
    val hour = raw.substring(startIndex = 0, endIndex = 2).toInt()
    val minute = raw.substring(startIndex = WIRE_TIME_MINUTE_START, endIndex = WIRE_TIME_MINUTE_END).toInt()
    return LocalTime.of(hour, minute)
}

/**
 * Formats this [LocalTime] as wire `"HH:MM"` (ignoring seconds/nanoseconds).
 */
public fun LocalTime.toWireTime(): String = "${twoDigits(hour)}:${twoDigits(minute)}"

internal fun twoDigits(value: Int): String = if (value < TWO_DIGIT_THRESHOLD) "0$value" else value.toString()

/**
 * Production [Clock] that re-reads [ZoneId.systemDefault] on every call so time-zone changes
 * move "today" immediately (03 §4, exception X2).
 */
// Reason: X2 — SystemZoneClock is the single production clock allowed to read system time and zone (02b F06).
@Suppress("ForbiddenMethodCall")
public object SystemZoneClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = Clock.system(zone)

    override fun instant(): Instant = Instant.now()

    override fun millis(): Long = System.currentTimeMillis()
}
