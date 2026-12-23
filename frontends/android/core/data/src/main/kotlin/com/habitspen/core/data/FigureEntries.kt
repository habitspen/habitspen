package com.habitspen.core.data

import com.habitspen.core.database.ChangeSet
import com.habitspen.core.domain.scoring.DayPoint
import com.habitspen.core.domain.scoring.DayView
import com.habitspen.core.domain.scoring.HabitStats
import com.habitspen.core.domain.scoring.StreakTable
import com.habitspen.core.model.HabitId
import java.time.LocalDate

internal const val MAX_SCORE_RANGES: Int = 16
internal const val MAX_PERFECT_RUNS: Int = 4
internal const val MAX_HABIT_STATS_DAYS: Int = 4
internal const val MAX_EARLIEST_DAYS: Int = 4
internal const val MAX_DAY_VIEWS: Int = 64

private const val ENTRY_OVERHEAD_BYTES: Long = 64L
private const val DAY_POINT_BYTES: Long = 48L
private const val DAY_ITEM_BYTES: Long = 48L
private const val HABIT_STATS_BYTES: Long = 128L
private const val STREAK_TABLE_BYTES_PER_DAY: Long = 4L

internal sealed interface CacheKey {
    data class Scores(val start: LocalDate, val end: LocalDate) : CacheKey
    data class PerfectRun(val day: LocalDate) : CacheKey
    data class HabitStatsDay(val today: LocalDate) : CacheKey
    data class EarliestDay(val today: LocalDate) : CacheKey
    data class DayViewDay(val day: LocalDate) : CacheKey
    data class StreakTableHabit(val habitId: HabitId) : CacheKey
}

internal sealed interface CachedFigure {
    data class ScoresValue(val start: LocalDate, val end: LocalDate, val points: List<DayPoint>) : CachedFigure
    data class PerfectRunValue(val day: LocalDate, val run: Int) : CachedFigure
    data class HabitStatsValue(val today: LocalDate, val stats: Map<HabitId, HabitStats>) : CachedFigure
    data class EarliestDayValue(val today: LocalDate, val earliest: LocalDate) : CachedFigure
    data class DayViewValue(val day: LocalDate, val view: DayView) : CachedFigure
    data class StreakTableValue(val habitId: HabitId, val entry: CachedStreakTable, val sizeBytes: Long) : CachedFigure
}

internal data class CachedStreakTable(val buildDate: LocalDate, val table: StreakTable)

internal class FiguresHooks(
    val onHabitStatsComputed: (HabitId) -> Unit = {},
    val onStreakTableBuilt: (HabitId) -> Unit = {},
    val onDayViewComputed: (LocalDate) -> Unit = {},
    val onScoreRangeComputed: (LocalDate, LocalDate) -> Unit = { _, _ -> },
    val onBeforeStore: () -> Unit = {},
)

/**
 * Unsynchronized backing maps and LRU byte accounting used strictly under [Figures]'s lock.
 */
internal class FigureMaps(private val budgetBytes: Long) {
    private val lruSizes = LinkedHashMap<CacheKey, Long>()
    private val scores = LinkedHashMap<Pair<LocalDate, LocalDate>, List<DayPoint>>()
    private val perfectRuns = LinkedHashMap<LocalDate, Int>()
    private val habitStats = LinkedHashMap<LocalDate, Map<HabitId, HabitStats>>()
    private val earliestDays = LinkedHashMap<LocalDate, LocalDate>()
    private val dayViews = LinkedHashMap<LocalDate, DayView>()
    private val streakTables = LinkedHashMap<HabitId, CachedStreakTable>()

    var totalBytes: Long = 0L
        private set

    val size: Int
        get() = lruSizes.size

    fun habitStatsDays(): List<LocalDate> = habitStats.keys.toList()

    fun dayView(day: LocalDate): DayView? = dayViews[day]

    fun scores(range: Pair<LocalDate, LocalDate>): List<DayPoint>? = scores[range]

    fun habitStats(today: LocalDate): Map<HabitId, HabitStats>? = habitStats[today]

    fun perfectRun(day: LocalDate): Int? = perfectRuns[day]

    fun earliestDay(today: LocalDate): LocalDate? = earliestDays[today]

    fun streakTable(habitId: HabitId): CachedStreakTable? = streakTables[habitId]

    fun storeFigure(figure: CachedFigure) {
        when (figure) {
            is CachedFigure.DayViewValue -> storeWithCap(
                key = CacheKey.DayViewDay(figure.day),
                sizeBytes = estimateDayViewBytes(figure.view),
            ) {
                evictKindCap(dayViews, MAX_DAY_VIEWS) { CacheKey.DayViewDay(it) }
                dayViews[figure.day] = figure.view
            }

            is CachedFigure.ScoresValue -> storeWithCap(
                key = CacheKey.Scores(start = figure.start, end = figure.end),
                sizeBytes = estimateScoresBytes(figure.points),
            ) {
                evictKindCap(scores, MAX_SCORE_RANGES) { CacheKey.Scores(start = it.first, end = it.second) }
                scores[figure.start to figure.end] = figure.points
            }

            is CachedFigure.HabitStatsValue -> storeWithCap(
                key = CacheKey.HabitStatsDay(figure.today),
                sizeBytes = estimateHabitStatsBytes(figure.stats),
            ) {
                evictKindCap(habitStats, MAX_HABIT_STATS_DAYS) { CacheKey.HabitStatsDay(it) }
                habitStats[figure.today] = figure.stats
            }

            is CachedFigure.PerfectRunValue -> storeWithCap(
                key = CacheKey.PerfectRun(figure.day),
                sizeBytes = estimateScalarBytes(),
            ) {
                evictKindCap(perfectRuns, MAX_PERFECT_RUNS) { CacheKey.PerfectRun(it) }
                perfectRuns[figure.day] = figure.run
            }

            is CachedFigure.EarliestDayValue -> storeWithCap(
                key = CacheKey.EarliestDay(figure.today),
                sizeBytes = estimateScalarBytes(),
            ) {
                evictKindCap(earliestDays, MAX_EARLIEST_DAYS) { CacheKey.EarliestDay(it) }
                earliestDays[figure.today] = figure.earliest
            }

            is CachedFigure.StreakTableValue -> storeWithCap(
                key = CacheKey.StreakTableHabit(figure.habitId),
                sizeBytes = figure.sizeBytes,
            ) {
                streakTables[figure.habitId] = figure.entry
            }
        }
    }

    fun applyPatch(changeSet: ChangeSet, patchedHabitStats: Map<LocalDate, Map<HabitId, HabitStats>>) {
        for (entryKey in changeSet.valueChanges) {
            invalidateForEntryChange(entryKey.habitId, entryKey.day)
        }
        // Readers may have cached another day between preparation and COMMIT.
        val firstEdit = changeSet.valueChanges.minOfOrNull { it.day }
        if (firstEdit != null) {
            for (day in habitStats.keys.toList()) {
                if (!day.isBefore(firstEdit) && day !in patchedHabitStats) {
                    removeKey(CacheKey.HabitStatsDay(day))
                }
            }
        }
        applyHabitStatsUpdates(patchedHabitStats)
        for (noteKey in changeSet.noteOnlyChanges) {
            removeKey(CacheKey.DayViewDay(noteKey.day))
        }
        val sideChanged = changeSet.journalsChanged ||
            changeSet.promptsChanged ||
            changeSet.journalEntriesChanged ||
            changeSet.dayNotesChanged
        if (sideChanged) {
            for (day in dayViews.keys.toList()) {
                removeKey(CacheKey.DayViewDay(day))
            }
        }
    }

    fun clearAll() {
        lruSizes.clear()
        scores.clear()
        perfectRuns.clear()
        habitStats.clear()
        earliestDays.clear()
        dayViews.clear()
        streakTables.clear()
        totalBytes = 0L
    }

    private fun storeWithCap(key: CacheKey, sizeBytes: Long, insert: () -> Unit) {
        if (sizeBytes > budgetBytes) return
        removeSize(key)
        insert()
        lruSizes[key] = sizeBytes
        totalBytes += sizeBytes
        evictOverBudget()
    }

    private fun <K, V> evictKindCap(map: LinkedHashMap<K, V>, maxEntries: Int, toKey: (K) -> CacheKey) {
        while (map.size >= maxEntries) {
            val oldest = map.entries.iterator().next().key
            removeKey(toKey(oldest))
        }
    }

    private fun applyHabitStatsUpdates(patchedHabitStats: Map<LocalDate, Map<HabitId, HabitStats>>) {
        for ((today, updates) in patchedHabitStats) {
            val existing = habitStats[today] ?: continue
            val merged = LinkedHashMap(existing)
            merged.putAll(updates)
            val frozen = merged.toMap()
            val key = CacheKey.HabitStatsDay(today)
            removeSize(key)
            val bytes = estimateHabitStatsBytes(frozen)
            if (bytes <= budgetBytes) {
                habitStats[today] = frozen
                lruSizes[key] = bytes
                totalBytes += bytes
                evictOverBudget()
            } else {
                habitStats.remove(today)
            }
        }
    }

    private fun invalidateForEntryChange(habitId: HabitId, day: LocalDate) {
        for (range in scores.keys.filter { !day.isBefore(it.first) && !day.isAfter(it.second) }) {
            removeKey(CacheKey.Scores(start = range.first, end = range.second))
        }
        for (today in perfectRuns.keys.filter { day.isBefore(it) }) {
            removeKey(CacheKey.PerfectRun(today))
        }
        removeKey(CacheKey.DayViewDay(day))
        removeKey(CacheKey.StreakTableHabit(habitId))
        val staleEarliest = earliestDays.entries
            .filter { (today, earliest) -> !day.isAfter(today) && !day.isAfter(earliest) }
            .map { it.key }
        for (today in staleEarliest) {
            removeKey(CacheKey.EarliestDay(today))
        }
    }

    private fun removeKey(key: CacheKey) {
        when (key) {
            is CacheKey.Scores -> scores.remove(key.start to key.end)
            is CacheKey.PerfectRun -> perfectRuns.remove(key.day)
            is CacheKey.HabitStatsDay -> habitStats.remove(key.today)
            is CacheKey.EarliestDay -> earliestDays.remove(key.today)
            is CacheKey.DayViewDay -> dayViews.remove(key.day)
            is CacheKey.StreakTableHabit -> streakTables.remove(key.habitId)
        }
        removeSize(key)
    }

    private fun evictOverBudget() {
        while (totalBytes > budgetBytes && lruSizes.isNotEmpty()) {
            val oldest = lruSizes.entries.iterator().next().key
            removeKey(oldest)
        }
    }

    private fun removeSize(key: CacheKey) {
        val oldBytes = lruSizes.remove(key) ?: return
        totalBytes -= oldBytes
    }
}

internal fun estimateScoresBytes(points: List<DayPoint>): Long =
    ENTRY_OVERHEAD_BYTES + points.size.toLong() * DAY_POINT_BYTES

internal fun estimateDayViewBytes(view: DayView): Long =
    ENTRY_OVERHEAD_BYTES + view.items.size.toLong() * DAY_ITEM_BYTES

internal fun estimateHabitStatsBytes(stats: Map<HabitId, HabitStats>): Long =
    ENTRY_OVERHEAD_BYTES + stats.size.toLong() * HABIT_STATS_BYTES

internal fun estimateStreakTableBytes(firstDay: LocalDate, buildDate: LocalDate): Long {
    val days = (buildDate.toEpochDay() - firstDay.toEpochDay() + 1L).coerceAtLeast(0L)
    return ENTRY_OVERHEAD_BYTES + days * STREAK_TABLE_BYTES_PER_DAY
}

internal fun estimateScalarBytes(): Long = ENTRY_OVERHEAD_BYTES
