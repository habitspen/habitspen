package com.habitspen.feature.stats.figures

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sign

private const val SCALE = 1_000

/** A score of 0 to 100 as the whole number shown for it: halves go up, as in Flutter. */
internal fun shownPercent(value: Double): Int = value.roundToInt()

/**
 * The mean of the scores there are, halves away from zero, worked out in whole numbers
 * (Flutter `avgRounded`); null without any.
 */
internal fun avgRounded(values: Iterable<Double?>): Int? {
    var sum = 0L
    var count = 0
    for (value in values) {
        if (value != null) {
            sum += (value * SCALE).roundToLong()
            count++
        }
    }
    if (count == 0) return null
    val whole = count.toLong() * SCALE
    return (sum.sign * ((2 * abs(sum) + whole) / (2 * whole))).toInt()
}
