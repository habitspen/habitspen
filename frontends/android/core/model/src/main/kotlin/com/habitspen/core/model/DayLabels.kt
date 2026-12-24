package com.habitspen.core.model

import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/**
 * A day of the Journal: `"Today, 8 Dec"`, `"Yesterday, 7 Dec"` or `"Sunday, 6 Dec"`, with the year
 * behind it when it isn't [today]'s (Flutter `journal_screen.dart` `journalDayLabel`).
 */
public fun journalDayLabel(day: LocalDate, today: LocalDate): String {
    val date = dayMonth(day) + yearWhenOther(day, today)
    return when (day) {
        today -> "Today, $date"
        today.minusDays(1) -> "Yesterday, $date"
        else -> "${WEEKDAY_LONG[day.weekdayIndex]}, $date"
    }
}

/**
 * A day of Stats and the Habit page: `"Today, 25 Nov"`, `"Yesterday, 24 Nov"` or `"Thu, 5 Nov"`,
 * with the year behind it when it isn't [today]'s (Flutter `stats_view.dart` `longDateLabel`).
 */
public fun longDateLabel(day: LocalDate, today: LocalDate): String {
    val date = dayMonth(day) + yearWhenOther(day, today)
    return when (day) {
        today -> "Today, $date"
        today.minusDays(1) -> "Yesterday, $date"
        else -> "${WEEKDAY_SHORT[day.weekdayIndex]}, $date"
    }
}

/**
 * The time of [moment] in [clock]'s zone: `"9:54"`, or `"09:54"` when [padded]
 * (Flutter `formatQuietTime` and `formatSheetTime`).
 */
public fun entryTime(moment: Instant, clock: Clock, padded: Boolean): String {
    val zoned = moment.atZone(clock.zone)
    val hour = if (padded) twoDigits(zoned.hour) else zoned.hour.toString()
    return "$hour:${twoDigits(zoned.minute)}"
}

private fun yearWhenOther(day: LocalDate, today: LocalDate): String = if (day.year == today.year) "" else " ${day.year}"
