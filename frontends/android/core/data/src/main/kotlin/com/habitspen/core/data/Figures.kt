package com.habitspen.core.data

import com.habitspen.core.database.ChangeSet
import com.habitspen.core.domain.scoring.DayPoint
import com.habitspen.core.domain.scoring.DayView
import com.habitspen.core.domain.scoring.HabitLog
import com.habitspen.core.domain.scoring.HabitStats
import com.habitspen.core.domain.scoring.Plan
import com.habitspen.core.domain.scoring.StreakTable
import com.habitspen.core.domain.scoring.Streaks
import com.habitspen.core.domain.scoring.dayPoints
import com.habitspen.core.domain.scoring.dayView
import com.habitspen.core.domain.scoring.earliestDataDay
import com.habitspen.core.domain.scoring.habitStats
import com.habitspen.core.domain.scoring.perfectRunBefore
import com.habitspen.core.domain.scoring.streaks
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import java.time.LocalDate

/**
 * Process-wide bounded cache of derived figures for the newest [Snapshot] (04 §8.1, §8.2, §9).
 *
 * Computations run outside the lock from any thread; results are stored only when both the snapshot
 * revision and trim generation are still current, enforcing per-category caps and [budgetBytes].
 */
public class Figures internal constructor(budgetBytes: Long, private val hooks: FiguresHooks = FiguresHooks()) {
    /** Creates a [Figures] cache capped at [budgetBytes]. */
    public constructor(budgetBytes: Long) : this(budgetBytes = budgetBytes, hooks = FiguresHooks())

    private val lock = Any()
    private val maps = FigureMaps(budgetBytes)
    private var currentRevision: Long = 0L
    private var currentGeneration: Long = 0L

    internal val estimatedBytes: Long
        get() = synchronized(lock) { maps.totalBytes }

    internal val cachedEntryCount: Int
        get() = synchronized(lock) { maps.size }

    internal val generation: Long
        get() = synchronized(lock) { currentGeneration }

    internal fun cachedHabitStatsDays(): List<LocalDate> = synchronized(lock) {
        maps.habitStatsDays()
    }

    internal fun computeHabitStatsForPatch(habit: Habit, log: HabitLog, today: LocalDate): HabitStats {
        hooks.onHabitStatsComputed(habit.id)
        return habitStats(habit = habit, log = log, today = today)
    }

    internal fun onReload(nextRevision: Long) {
        synchronized(lock) {
            currentRevision = nextRevision
            maps.clearAll()
        }
    }

    internal fun trim() {
        synchronized(lock) {
            currentGeneration++
            maps.clearAll()
        }
    }

    internal fun applyPatch(
        nextRevision: Long,
        changeSet: ChangeSet,
        patchedHabitStats: Map<LocalDate, Map<HabitId, HabitStats>>,
    ) {
        synchronized(lock) {
            currentRevision = nextRevision
            maps.applyPatch(changeSet, patchedHabitStats)
        }
    }

    internal fun dayViewFor(snapshot: Snapshot, day: LocalDate): DayView = getOrCompute(
        revision = snapshot.revision,
        readCached = { maps.dayView(day) },
        compute = {
            hooks.onDayViewComputed(day)
            dayView(
                day = day,
                habits = snapshot.habits,
                logs = snapshot.logs,
                withNote = snapshot.notedDays[day].orEmpty(),
            )
        },
        wrap = { CachedFigure.DayViewValue(day = day, view = it) },
    )

    internal fun scoresFor(snapshot: Snapshot, start: LocalDate, end: LocalDate): List<DayPoint> = getOrCompute(
        revision = snapshot.revision,
        readCached = { maps.scores(start to end) },
        compute = {
            hooks.onScoreRangeComputed(start, end)
            dayPoints(habits = snapshot.habits, logs = snapshot.logs, start = start, end = end)
        },
        wrap = { CachedFigure.ScoresValue(start = start, end = end, points = it) },
    )

    internal fun habitStatsFor(snapshot: Snapshot, today: LocalDate): Map<HabitId, HabitStats> = getOrCompute(
        revision = snapshot.revision,
        readCached = { maps.habitStats(today) },
        compute = {
            val computed = LinkedHashMap<HabitId, HabitStats>(snapshot.habits.size)
            for (habit in snapshot.habits) {
                hooks.onHabitStatsComputed(habit.id)
                computed[habit.id] = habitStats(habit, snapshot.logs[habit.id] ?: HabitLog.EMPTY, today)
            }
            computed.toMap()
        },
        wrap = { CachedFigure.HabitStatsValue(today = today, stats = it) },
    )

    internal fun streaksOnFor(snapshot: Snapshot, day: LocalDate, clockToday: LocalDate): Map<HabitId, Streaks> {
        val out = LinkedHashMap<HabitId, Streaks>(snapshot.habits.size)
        for (habit in snapshot.habits) {
            val log = snapshot.logs[habit.id] ?: HabitLog.EMPTY
            out[habit.id] = streakForHabit(snapshot.revision, habit, log, day, clockToday)
        }
        return out.toMap()
    }

    internal fun perfectRunBeforeFor(snapshot: Snapshot, day: LocalDate): Int = getOrCompute(
        revision = snapshot.revision,
        readCached = { maps.perfectRun(day) },
        compute = { perfectRunBefore(day = day, habits = snapshot.habits, logs = snapshot.logs) },
        wrap = { CachedFigure.PerfectRunValue(day = day, run = it) },
    )

    internal fun earliestDataDayFor(snapshot: Snapshot, today: LocalDate): LocalDate = getOrCompute(
        revision = snapshot.revision,
        readCached = { maps.earliestDay(today) },
        compute = { earliestDataDay(habits = snapshot.habits, logs = snapshot.logs, today = today) },
        wrap = { CachedFigure.EarliestDayValue(today = today, earliest = it) },
    )

    private fun <T> getOrCompute(
        revision: Long,
        readCached: () -> T?,
        compute: () -> T,
        wrap: (T) -> CachedFigure,
    ): T {
        val stamp = readStampOrNull(revision)
        if (stamp != null) {
            readIfCurrent(stamp, readCached)?.let { return it }
        }
        val computed = compute()
        if (stamp != null) {
            hooks.onBeforeStore()
            storeIfCurrent(stamp, wrap(computed))
        }
        return computed
    }

    private fun streakForHabit(
        revision: Long,
        habit: Habit,
        log: HabitLog,
        day: LocalDate,
        clockToday: LocalDate,
    ): Streaks {
        val stamp = readStampOrNull(revision) ?: return streaks(Plan(habit), log, day)
        val cached = readIfCurrent(stamp) { maps.streakTable(habit.id) }
        if (cached != null) {
            cached.table.on(day)?.let { return it }
            if (day.isAfter(clockToday) || !day.isAfter(cached.buildDate)) {
                return streaks(Plan(habit), log, day)
            }
        }
        return buildAndCacheStreakTable(stamp, habit, log, day, clockToday)
    }

    private fun buildAndCacheStreakTable(
        stamp: Pair<Long, Long>,
        habit: Habit,
        log: HabitLog,
        day: LocalDate,
        clockToday: LocalDate,
    ): Streaks {
        val plan = Plan(habit)
        hooks.onStreakTableBuilt(habit.id)
        val built = StreakTable.build(plan = plan, log = log, today = clockToday)
        if (built != null) {
            val firstDay = earliestOf(startDate = habit.startDate, firstLog = log.firstDay)
            val entryBytes = estimateStreakTableBytes(firstDay = firstDay, buildDate = clockToday)
            hooks.onBeforeStore()
            storeIfCurrent(
                stamp = stamp,
                figure = CachedFigure.StreakTableValue(
                    habitId = habit.id,
                    entry = CachedStreakTable(buildDate = clockToday, table = built),
                    sizeBytes = entryBytes,
                ),
            )
        }
        return built?.on(day) ?: streaks(plan = plan, log = log, today = day)
    }

    private fun earliestOf(startDate: LocalDate, firstLog: LocalDate?): LocalDate =
        if (firstLog != null && firstLog.isBefore(startDate)) firstLog else startDate

    private fun readStampOrNull(revision: Long): Pair<Long, Long>? = synchronized(lock) {
        if (revision == currentRevision) revision to currentGeneration else null
    }

    private fun <T> readIfCurrent(stamp: Pair<Long, Long>, reader: () -> T?): T? = synchronized(lock) {
        if (currentRevision == stamp.first && currentGeneration == stamp.second) reader() else null
    }

    private fun storeIfCurrent(stamp: Pair<Long, Long>, figure: CachedFigure) {
        synchronized(lock) {
            if (currentRevision != stamp.first || currentGeneration != stamp.second) return
            maps.storeFigure(figure)
        }
    }
}
