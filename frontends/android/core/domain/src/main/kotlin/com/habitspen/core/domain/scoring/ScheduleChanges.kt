package com.habitspen.core.domain.scoring

import com.habitspen.core.domain.limits.MAX_SCHEDULE_SEGMENTS
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.normalizeSchedule
import java.time.LocalDate

/**
 * Returns a new schedule where [weekdays] applies from [effectiveFrom] onwards while keeping earlier
 * segments untouched (03b §2.2 rule 13).
 */
public fun changeWeekdays(
    schedule: List<ScheduleSegment>,
    weekdays: WeekdayMask,
    effectiveFrom: LocalDate,
): List<ScheduleSegment> {
    val kept = schedule.filter { it.start.isBefore(effectiveFrom) }
    if (kept.isNotEmpty() && kept.last().weekdays == weekdays) return kept
    return kept + ScheduleSegment(start = effectiveFrom, weekdays = weekdays)
}

/**
 * Shortens [schedule] to at most [maxSegments] parts without changing whether any day from [startDate]
 * onwards is due (owner decision K7, choice C8; 03b §2.3). Returns null when that is not possible.
 */
public fun shortenSchedule(
    schedule: List<ScheduleSegment>,
    startDate: LocalDate,
    maxSegments: Int = MAX_SCHEDULE_SEGMENTS,
): List<ScheduleSegment>? {
    if (schedule.size <= maxSegments) return schedule

    val normalized = normalizeSchedule(schedule)
    var segs = collapseAdjacent(dropHiddenBeforeStart(normalized, startDate))

    if (segs.size > maxSegments) {
        segs = dropRedundantInteriorSegments(segs, maxSegments)
    }

    return if (segs.size > maxSegments) null else segs
}

private fun dropHiddenBeforeStart(normalized: List<ScheduleSegment>, startDate: LocalDate): List<ScheduleSegment> {
    var lastBeforeIndex = -1
    for (i in normalized.indices) {
        if (!normalized[i].start.isAfter(startDate)) {
            lastBeforeIndex = i
        } else {
            break
        }
    }
    if (lastBeforeIndex <= 0) return normalized
    return normalized.subList(fromIndex = lastBeforeIndex, toIndex = normalized.size).toList()
}

private fun collapseAdjacent(segs: List<ScheduleSegment>): List<ScheduleSegment> {
    val out = ArrayList<ScheduleSegment>(segs.size)
    for (seg in segs) {
        if (out.isEmpty() || out.last().weekdays != seg.weekdays) {
            out.add(seg)
        }
    }
    return out.toList()
}

private fun dropRedundantInteriorSegments(initial: List<ScheduleSegment>, maxSegments: Int): List<ScheduleSegment> {
    var segs = initial
    var i = 1
    while (i < segs.size - 1 && segs.size > maxSegments) {
        val redundant = sameWindowDue(
            prevMask = segs[i - 1].weekdays,
            mask = segs[i].weekdays,
            windowStart = segs[i].start,
            windowEnd = segs[i + 1].start,
        )
        if (redundant) {
            val without = ArrayList<ScheduleSegment>(segs.size - 1)
            for (idx in segs.indices) {
                if (idx != i) without.add(segs[idx])
            }
            segs = collapseAdjacent(without)
            i = maxOf(a = 1, b = i - 1)
        } else {
            i++
        }
    }
    return segs
}

private fun sameWindowDue(
    prevMask: WeekdayMask,
    mask: WeekdayMask,
    windowStart: LocalDate,
    windowEnd: LocalDate,
): Boolean {
    val startEpoch = windowStart.toDayNumber()
    val endEpoch = windowEnd.toDayNumber()
    val span = endEpoch - startEpoch
    if (span >= DAYS_PER_WEEK) return prevMask == mask
    val prevBits = prevMask.bits
    val curBits = mask.bits
    for (offset in 0 until span) {
        val weekday = weekdayOfEpochDay(startEpoch + offset)
        if (((prevBits ushr weekday) and 1) != ((curBits ushr weekday) and 1)) {
            return false
        }
    }
    return true
}
