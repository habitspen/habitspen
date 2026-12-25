package com.habitspen.core.reminders

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

private const val DAYS_AHEAD = 7L

/**
 * The first moment after [after] at which it is [weekday], [time] in [zone]
 * (stage-d-reminders.md §3.2). Java moves a time the clocks skip by the length of the gap, and takes
 * the first of a time that comes twice.
 */
internal fun nextRing(weekday: DayOfWeek, time: LocalTime, zone: ZoneId, after: Instant): Instant {
    val today = after.atZone(zone).toLocalDate()
    return (0L..DAYS_AHEAD)
        .map { today.plusDays(it) }
        .filter { it.dayOfWeek == weekday }
        .map { ZonedDateTime.of(it, time, zone).toInstant() }
        .first { it > after }
}
