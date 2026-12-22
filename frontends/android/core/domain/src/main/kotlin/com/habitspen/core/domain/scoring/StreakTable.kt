package com.habitspen.core.domain.scoring

import java.time.LocalDate

/**
 * Precomputed O(1) lookup table of a habit's current and best streaks for any day up to the build date
 * (03b §2.4). Callers fall back to [streaks] when [build] or [on] returns null.
 */
public class StreakTable private constructor(
    private val firstEpochDay: Int,
    private val runs: ShortArray,
    private val bests: ShortArray,
    private val plan: Plan,
    private val log: HabitLog,
) {
    /**
     * Returns current and best streaks as of [day], or null when [day] lies past this table or more than
     * [MAX_HISTORY_DAYS] after its first day.
     */
    public fun on(day: LocalDate): Streaks? {
        val dayEpoch = day.toDayNumber()
        if (dayEpoch < firstEpochDay) return Streaks(current = 0, best = 0)
        val index = dayEpoch - firstEpochDay
        if (index >= runs.size) return null

        val runBefore = if (index > 0) runs[index - 1].toInt() else 0
        val bestBefore = if (index > 0) bests[index - 1].toInt() else 0
        val value = log.valueOnEpochDay(dayEpoch)
        val current = when {
            isSuccess(plan.kind, value) -> runBefore + 1
            value != null && plan.isScheduledEpochDay(dayEpoch) -> 0
            else -> runBefore
        }
        return Streaks(current = current, best = maxOf(a = current, b = bestBefore))
    }

    /** Builder for [StreakTable]. */
    public companion object {
        /**
         * Builds a [StreakTable] covering `first..today`, or returns null when the habit starts after [today]
         * or more than [MAX_HISTORY_DAYS] before [today] (03b §2.4).
         */
        public fun build(plan: Plan, log: HabitLog, today: LocalDate): StreakTable? {
            val todayEpoch = today.toDayNumber()
            val firstEpoch = log.firstEpochDayOrNull()?.let { minOf(a = plan.startEpochDay, b = it) }
                ?: plan.startEpochDay
            if (firstEpoch > todayEpoch || firstEpoch < todayEpoch - MAX_HISTORY_DAYS) {
                return null
            }

            val count = todayEpoch - firstEpoch + 1
            val runs = ShortArray(count)
            val bests = ShortArray(count)
            var run = 0
            var best = 0
            var logCursor = log.indexOfFirstAtOrAfter(firstEpoch)
            var segCursor = plan.segmentIndexAt(firstEpoch)

            for (i in 0 until count) {
                val epochDay = firstEpoch + i
                val value = if (logCursor < log.size && log.dayAt(logCursor) == epochDay) {
                    log.valueAt(logCursor++)
                } else {
                    null
                }
                segCursor = plan.advanceSegmentIndex(segCursor, epochDay)
                if (isSuccess(plan.kind, value)) {
                    run++
                } else if (plan.isScheduledWithSegment(epochDay, segCursor)) {
                    run = 0
                }
                if (run > best) best = run
                runs[i] = run.toShort()
                bests[i] = best.toShort()
            }

            return StreakTable(
                firstEpochDay = firstEpoch,
                runs = runs,
                bests = bests,
                plan = plan,
                log = log,
            )
        }
    }
}
