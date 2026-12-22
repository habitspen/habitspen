package com.habitspen.core.domain.scoring

import java.time.LocalDate

internal const val COMPLETE_VALUE: Int = 100
internal const val DAYS_PER_WEEK: Int = 7
private const val EPOCH_WEEKDAY_OFFSET: Int = 3

/**
 * Converts a calendar [LocalDate] into an epoch-day integer for zone-free arithmetic (03b §1).
 */
internal fun LocalDate.toDayNumber(): Int = toEpochDay().toInt()

/**
 * Computes Monday = 0 … Sunday = 6 for an epoch-day integer (1970-01-01 was Thursday, index 3).
 */
internal fun weekdayOfEpochDay(epochDay: Int): Int = Math.floorMod(epochDay + EPOCH_WEEKDAY_OFFSET, DAYS_PER_WEEK)
