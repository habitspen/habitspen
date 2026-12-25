package com.habitspen.core.model

import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToLong

private const val NOW_BELOW_SECONDS = 90
private const val PER_STEP = 60.0
private const val HOURS_PER_DAY = 24

/**
 * How long ago [moment] was, as today's app words it: `"just now"`, `"5 minutes ago"`,
 * `"2 hours ago"`, `"yesterday"`, `"3 days ago"` (Flutter `dates.dart` `timeAgo`).
 */
public fun timeAgo(moment: Instant, clock: Clock): String {
    val seconds = Duration.between(moment, clock.instant()).seconds
    if (seconds < NOW_BELOW_SECONDS) return "just now"
    val minutes = (seconds / PER_STEP).roundToLong()
    if (minutes < PER_STEP) return "$minutes minutes ago"
    val hours = (minutes / PER_STEP).roundToLong()
    if (hours < HOURS_PER_DAY) return if (hours == 1L) "1 hour ago" else "$hours hours ago"
    val days = (hours / HOURS_PER_DAY.toDouble()).roundToLong()
    return if (days == 1L) "yesterday" else "$days days ago"
}
