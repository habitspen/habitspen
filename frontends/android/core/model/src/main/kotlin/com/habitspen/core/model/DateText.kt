package com.habitspen.core.model

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

private const val EN_DASH_SEPARATOR = " \u2013 "

/** Fixed English 3-letter weekday names, Monday first (`Mon`…`Sun`). */
public val WEEKDAY_SHORT: List<String> = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

/** Fixed English full weekday names, Monday first (`Monday`…`Sunday`). */
public val WEEKDAY_LONG: List<String> = listOf(
    "Monday",
    "Tuesday",
    "Wednesday",
    "Thursday",
    "Friday",
    "Saturday",
    "Sunday",
)

/** Fixed English 3-letter month names (`Jan`…`Dec`). */
public val MONTH_SHORT: List<String> = listOf(
    "Jan",
    "Feb",
    "Mar",
    "Apr",
    "May",
    "Jun",
    "Jul",
    "Aug",
    "Sep",
    "Oct",
    "Nov",
    "Dec",
)

/** Fixed English full month names (`January`…`December`). */
public val MONTH_LONG: List<String> = listOf(
    "January",
    "February",
    "March",
    "April",
    "May",
    "June",
    "July",
    "August",
    "September",
    "October",
    "November",
    "December",
)

/** Formats [day] as `"14 Jan 2027"` (Flutter `dates.dart` `dayMonthYear`, SH-13). */
public fun dayMonthYear(day: LocalDate): String = "${day.dayOfMonth} ${MONTH_SHORT[day.monthValue - 1]} ${day.year}"

/**
 * Formats [moment] in [clock]'s zone as `"Nov 19, 14:05"`, or `"Nov 19, 2025, 14:05"` when
 * outside [clock]'s current year (Flutter `dates.dart` `dateTimeShort`, SH-13).
 */
public fun dateTimeShort(moment: Instant, clock: Clock): String {
    val zoned = moment.atZone(clock.zone)
    val todayYear = LocalDate.now(clock).year
    val yearSuffix = if (zoned.year == todayYear) "" else ", ${zoned.year}"
    val month = MONTH_SHORT[zoned.monthValue - 1]
    val time = "${twoDigits(zoned.hour)}:${twoDigits(zoned.minute)}"
    return "$month ${zoned.dayOfMonth}$yearSuffix, $time"
}

/** Formats [day] as `"5 Nov"` (Flutter `stats_view.dart` `shortDateLabel`, SH-13). */
public fun dayMonth(day: LocalDate): String = "${day.dayOfMonth} ${MONTH_SHORT[day.monthValue - 1]}"

/** Formats [day] as `"25 November 2026"` (Flutter `stats_view.dart` `throughDate`, SH-13). */
public fun dayMonthYearLong(day: LocalDate): String = "${day.dayOfMonth} ${MONTH_LONG[day.monthValue - 1]} ${day.year}"

/** Formats [month] as `"November 2026"` (Flutter `monthTitle` / `monthYearLabel`, SH-13). */
public fun monthYear(month: YearMonth): String = "${MONTH_LONG[month.monthValue - 1]} ${month.year}"

/**
 * Formats [day] as `"Nov 15"`, or `"Nov 15, 2025"` when [withYear] is true
 * (Flutter `today_view.dart` `shortMonthDay`, SH-13).
 */
public fun monthDay(day: LocalDate, withYear: Boolean = false): String {
    val base = "${MONTH_SHORT[day.monthValue - 1]} ${day.dayOfMonth}"
    return if (withYear) "$base, ${day.year}" else base
}

/**
 * Formats [day] as `"Sunday, November 15"`, appending `", YYYY"` whenever outside [today]'s year
 * (Flutter `today_view.dart` `longWeekdayMonthDay`, SH-13).
 */
public fun weekdayMonthDay(day: LocalDate, today: LocalDate): String {
    val base = "${WEEKDAY_LONG[day.weekdayIndex]}, ${MONTH_LONG[day.monthValue - 1]} ${day.dayOfMonth}"
    return if (day.year != today.year) "$base, ${day.year}" else base
}

/**
 * Formats a Monday-to-Sunday week range with an en dash: `"Nov 9 – Nov 15"`, `"Nov 9 – Nov 15, 2025"`,
 * or `"Dec 29, 2025 – Jan 4, 2026"` (Flutter `today_view.dart` `weekRangeText`, SH-13).
 */
public fun weekRange(first: LocalDate, last: LocalDate, today: LocalDate): String = when {
    first.year != last.year ->
        "${monthDay(first, withYear = true)}$EN_DASH_SEPARATOR${monthDay(last, withYear = true)}"

    first.year != today.year ->
        "${monthDay(first)}$EN_DASH_SEPARATOR${monthDay(last, withYear = true)}"

    else ->
        "${monthDay(first)}$EN_DASH_SEPARATOR${monthDay(last)}"
}
