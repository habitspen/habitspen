package com.habitspen.core.domain.scoring

import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import java.time.LocalDate

/**
 * Compiled scheduling plan for one [Habit], made once per habit per snapshot (03b §2.1, §2.2 rule 1).
 */
public class Plan(habit: Habit) {
    /** Logging mode of the habit. */
    public val kind: HabitKind = habit.kind

    /** Score weight (`1`, `2`, or `3`), matching `Importance.wire`. */
    public val importance: Int = habit.importance.wire

    internal val startEpochDay: Int = habit.startDate.toDayNumber()
    private val archivedEpochDay: Int = habit.archivedOn?.toDayNumber() ?: Int.MAX_VALUE
    private val segmentStarts: IntArray
    private val segmentMasks: IntArray

    init {
        val schedule = habit.schedule
        if (schedule.isEmpty()) {
            segmentStarts = intArrayOf(startEpochDay)
            segmentMasks = intArrayOf(WeekdayMask.EVERY_DAY.bits)
        } else {
            segmentStarts = IntArray(schedule.size) { index -> schedule[index].start.toDayNumber() }
            segmentMasks = IntArray(schedule.size) { index -> schedule[index].weekdays.bits }
        }
    }

    /**
     * True when the habit is scheduled on [day]: false before its start date, false on and after
     * its archive date, otherwise determined by the active schedule segment's weekday mask.
     */
    public fun isScheduled(day: LocalDate): Boolean = isScheduledEpochDay(day.toDayNumber())

    internal fun isScheduledEpochDay(epochDay: Int): Boolean {
        if (epochDay < startEpochDay || epochDay >= archivedEpochDay) return false
        return isScheduledWithSegment(epochDay, segmentIndexAt(epochDay))
    }

    internal fun segmentIndexAt(epochDay: Int): Int {
        val found = segmentStarts.binarySearch(epochDay)
        return if (found >= 0) found else maxOf(a = 0, b = -found - 2)
    }

    internal fun advanceSegmentIndex(currentIndex: Int, epochDay: Int): Int {
        var idx = currentIndex
        val last = segmentStarts.size - 1
        while (idx < last && segmentStarts[idx + 1] <= epochDay) {
            idx++
        }
        return idx
    }

    internal fun retreatSegmentIndex(currentIndex: Int, epochDay: Int): Int {
        var idx = currentIndex
        while (idx > 0 && segmentStarts[idx] > epochDay) {
            idx--
        }
        return idx
    }

    internal fun isScheduledWithSegment(epochDay: Int, segmentIndex: Int): Boolean {
        if (epochDay < startEpochDay || epochDay >= archivedEpochDay) return false
        val mask = segmentMasks[segmentIndex]
        return ((mask ushr weekdayOfEpochDay(epochDay)) and 1) == 1
    }
}
