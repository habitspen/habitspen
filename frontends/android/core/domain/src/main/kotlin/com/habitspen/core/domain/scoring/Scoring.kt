package com.habitspen.core.domain.scoring

import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import java.time.LocalDate

private const val ROUND_NUMERATOR_SCALE = 20L
private const val ROUND_DENOMINATOR_SCALE = 2L
private const val TENTHS_DIVISOR = 10.0
private const val PERCENT_SCALE = 100L
private const val WINDOW_7_DAYS = 7
private const val WINDOW_30_DAYS = 30
private const val WINDOW_90_DAYS = 90
private const val DAY_EMPTY = 0
private const val DAY_PERFECT = 1
private const val DAY_IMPERFECT = -1

/**
 * Computes `[numerator] / [denominator]` rounded to one decimal with halves rounding up,
 * using whole-number arithmetic so server, web, and phone always agree (03b §2.2 rule 3).
 */
public fun oneDecimal(numerator: Long, denominator: Long): Double {
    require(numerator >= 0L) { "numerator must be non-negative, was $numerator" }
    require(denominator > 0L) { "denominator must be positive, was $denominator" }
    val scaled = (ROUND_NUMERATOR_SCALE * numerator + denominator) / (ROUND_DENOMINATOR_SCALE * denominator)
    return scaled / TENTHS_DIVISOR
}

/**
 * True when [value] counts as a streak/rate success for [kind] (03b §2.2 rule 4).
 */
public fun isSuccess(kind: HabitKind, value: Int?): Boolean {
    if (value == null) return false
    return when (kind) {
        HabitKind.PERCENT -> value > 0
        HabitKind.CHECK, HabitKind.AVOID -> value >= COMPLETE_VALUE
    }
}

/**
 * True when [value] is logged and reached 100 ("x of y done", Completed section, perfect day; 03b §2.2 rule 5).
 */
public fun isComplete(value: Int?): Boolean = value != null && value >= COMPLETE_VALUE

/**
 * Computes the importance-weighted daily score from [items], or null when total importance is 0 (03b §2.2 rule 6).
 */
public fun dayScore(items: List<Counted>): Double? {
    var totalImportance = 0L
    var earned = 0L
    for (item in items) {
        totalImportance += item.importance.toLong()
        earned += item.importance.toLong() * (item.value ?: 0).toLong()
    }
    if (totalImportance == 0L) return null
    return oneDecimal(numerator = earned, denominator = totalImportance)
}

/**
 * Computes score and completion counts for [items] counting on one day (03b §2.2 rule 7).
 */
public fun dayTotals(items: List<Counted>): DayTotals {
    var totalImportance = 0L
    var earned = 0L
    var done = 0
    var complete = 0
    var logged = 0
    for (item in items) {
        val value = item.value
        totalImportance += item.importance.toLong()
        earned += item.importance.toLong() * (value ?: 0).toLong()
        if (isSuccess(item.kind, value)) done++
        if (isComplete(value)) complete++
        if (value != null) logged++
    }
    val score = if (totalImportance == 0L) null else oneDecimal(numerator = earned, denominator = totalImportance)
    return DayTotals(
        score = score,
        due = items.size,
        done = done,
        complete = complete,
        logged = logged,
    )
}

/**
 * Builds the [DayView] for [day] across [habits] (live habits in Habit order, archived included),
 * matching [logs] and note flags [withNote] (03b §2.2 rule 8).
 */
public fun dayView(
    day: LocalDate,
    habits: List<Habit>,
    logs: Map<HabitId, HabitLog>,
    withNote: Set<HabitId>,
): DayView {
    val epochDay = day.toDayNumber()
    val items = ArrayList<DayItem>()
    val counted = ArrayList<Counted>()
    for (habit in habits) {
        val value = logs[habit.id]?.valueOnEpochDay(epochDay)
        val plan = Plan(habit)
        if (value == null && !plan.isScheduledEpochDay(epochDay)) continue
        items.add(DayItem(habit = habit, value = value, hasNote = habit.id in withNote))
        counted.add(Counted(kind = habit.kind, importance = plan.importance, value = value))
    }
    return DayView(day = day, items = items.toList(), totals = dayTotals(counted))
}

/**
 * Computes a [DayPoint] for every calendar day from [start] to [end] inclusive (03b §2.2 rule 8).
 */
public fun dayPoints(
    habits: List<Habit>,
    logs: Map<HabitId, HabitLog>,
    start: LocalDate,
    end: LocalDate,
): List<DayPoint> {
    val startEpoch = start.toDayNumber()
    val endEpoch = end.toDayNumber()
    if (startEpoch > endEpoch) return emptyList()

    val count = habits.size
    val plans = Array(count) { index -> Plan(habits[index]) }
    val habitLogs = Array(count) { index -> logs[habits[index].id] ?: HabitLog.EMPTY }
    val logCursors = IntArray(count) { index -> habitLogs[index].indexOfFirstAtOrAfter(startEpoch) }
    val segCursors = IntArray(count) { index -> plans[index].segmentIndexAt(startEpoch) }

    val points = ArrayList<DayPoint>(endEpoch - startEpoch + 1)
    for (epochDay in startEpoch..endEpoch) {
        val totals = totalsForEpochDay(epochDay, plans, habitLogs, logCursors, segCursors)
        points.add(DayPoint(day = LocalDate.ofEpochDay(epochDay.toLong()), totals = totals))
    }
    return points.toList()
}

private fun totalsForEpochDay(
    epochDay: Int,
    plans: Array<Plan>,
    habitLogs: Array<HabitLog>,
    logCursors: IntArray,
    segCursors: IntArray,
): DayTotals {
    var totalImportance = 0L
    var earned = 0L
    var due = 0
    var done = 0
    var complete = 0
    var logged = 0
    for (i in plans.indices) {
        val value = readForward(habitLogs[i], logCursors, i, epochDay)
        val plan = plans[i]
        val segIndex = plan.advanceSegmentIndex(segCursors[i], epochDay)
        segCursors[i] = segIndex
        if (value == null && !plan.isScheduledWithSegment(epochDay, segIndex)) continue
        due++
        totalImportance += plan.importance.toLong()
        earned += plan.importance.toLong() * (value ?: 0).toLong()
        if (isSuccess(plan.kind, value)) done++
        if (isComplete(value)) complete++
        if (value != null) logged++
    }
    val score = if (totalImportance == 0L) null else oneDecimal(numerator = earned, denominator = totalImportance)
    return DayTotals(score = score, due = due, done = done, complete = complete, logged = logged)
}

/**
 * Computes current and best streaks for [plan] and [log] as of [today] (03b §2.2 rule 9).
 */
public fun streaks(plan: Plan, log: HabitLog, today: LocalDate): Streaks {
    val todayEpoch = today.toDayNumber()
    val earliest = log.firstEpochDayOrNull()?.let { minOf(a = plan.startEpochDay, b = it) } ?: plan.startEpochDay
    val firstEpoch = maxOf(a = earliest, b = todayEpoch - MAX_HISTORY_DAYS)
    if (firstEpoch > todayEpoch) return Streaks(current = 0, best = 0)

    var run = 0
    var best = 0
    var logCursor = log.indexOfFirstAtOrAfter(firstEpoch)
    var segCursor = plan.segmentIndexAt(firstEpoch)
    for (epochDay in firstEpoch..todayEpoch) {
        val value = if (logCursor < log.size && log.dayAt(logCursor) == epochDay) {
            log.valueAt(logCursor++)
        } else {
            null
        }
        segCursor = plan.advanceSegmentIndex(segCursor, epochDay)
        if (isSuccess(plan.kind, value)) {
            run++
        } else if (plan.isScheduledWithSegment(epochDay, segCursor) && !(epochDay == todayEpoch && value == null)) {
            run = 0
        }
        if (run > best) best = run
    }
    return Streaks(current = run, best = best)
}

/**
 * Computes success rate (%) and average value over the [window] days ending on [today] (03b §2.2 rule 10).
 */
public fun windowStats(plan: Plan, log: HabitLog, today: LocalDate, window: Int): WindowStats {
    require(window >= 0) { "window must be non-negative, was $window" }
    if (window == 0) return WindowStats(rate = null, average = null)

    val todayEpoch = today.toDayNumber()
    val startEpoch = todayEpoch - window + 1
    var due = 0
    var done = 0
    var total = 0L
    var logCursor = log.indexOfFirstAtOrAfter(startEpoch)
    var segCursor = plan.segmentIndexAt(startEpoch)

    for (epochDay in startEpoch..todayEpoch) {
        val value = if (logCursor < log.size && log.dayAt(logCursor) == epochDay) {
            log.valueAt(logCursor++)
        } else {
            null
        }
        segCursor = plan.advanceSegmentIndex(segCursor, epochDay)
        val scheduled = plan.isScheduledWithSegment(epochDay, segCursor)
        if (value == null && (epochDay == todayEpoch || !scheduled)) continue
        due++
        if (isSuccess(plan.kind, value)) done++
        total += (value ?: 0).toLong()
    }
    if (due == 0) return WindowStats(rate = null, average = null)
    return WindowStats(
        rate = oneDecimal(numerator = PERCENT_SCALE * done.toLong(), denominator = due.toLong()),
        average = oneDecimal(numerator = total, denominator = due.toLong()),
    )
}

/**
 * Computes streaks, 7/30/90-day rates and averages, and total successes up to [today] for [habit] (03b §2.2 rule 11).
 */
public fun habitStats(habit: Habit, log: HabitLog, today: LocalDate): HabitStats {
    val plan = Plan(habit)
    val habitStreaks = streaks(plan, log, today)
    val w7 = windowStats(plan, log, today, WINDOW_7_DAYS)
    val w30 = windowStats(plan, log, today, WINDOW_30_DAYS)
    val w90 = windowStats(plan, log, today, WINDOW_90_DAYS)
    val todayEpoch = today.toDayNumber()
    var totalDone = 0
    for (i in 0 until log.size) {
        if (log.dayAt(i) > todayEpoch) break
        if (isSuccess(habit.kind, log.valueAt(i))) totalDone++
    }
    return HabitStats(
        streaks = habitStreaks,
        rate7 = w7.rate,
        rate30 = w30.rate,
        rate90 = w90.rate,
        average7 = w7.average,
        average30 = w30.average,
        average90 = w90.average,
        totalDone = totalDone,
    )
}

/**
 * Returns the earliest start date or logged day across [habits] and [logs], clamped to at most [today]
 * (03b §2.2 rule 12).
 */
public fun earliestDataDay(habits: List<Habit>, logs: Map<HabitId, HabitLog>, today: LocalDate): LocalDate {
    var earliest = today.toDayNumber()
    for (habit in habits) {
        earliest = minOf(a = earliest, b = habit.startDate.toDayNumber())
    }
    for (log in logs.values) {
        val first = log.firstEpochDayOrNull()
        if (first != null && first < earliest) earliest = first
    }
    return LocalDate.ofEpochDay(earliest.toLong())
}

/**
 * Counts consecutive perfect (exact 100%) days immediately before [day], skipping days where nothing counts,
 * capped at [MAX_HISTORY_DAYS] (03b §2.5).
 */
public fun perfectRunBefore(day: LocalDate, habits: List<Habit>, logs: Map<HabitId, HabitLog>): Int {
    if (habits.isEmpty()) return 0
    val targetEpoch = day.toDayNumber()
    val yesterdayEpoch = targetEpoch - 1
    var earliestEpoch = earliestDataDay(habits, logs, day).toDayNumber()
    val historyFloor = targetEpoch - MAX_HISTORY_DAYS
    if (earliestEpoch < historyFloor) earliestEpoch = historyFloor
    if (earliestEpoch > yesterdayEpoch) return 0

    val count = habits.size
    val plans = Array(count) { index -> Plan(habits[index]) }
    val habitLogs = Array(count) { index -> logs[habits[index].id] ?: HabitLog.EMPTY }
    val logCursors = IntArray(count) { index -> habitLogs[index].indexOfLastAtOrBefore(yesterdayEpoch) }
    val segCursors = IntArray(count) { index -> plans[index].segmentIndexAt(yesterdayEpoch) }

    var streak = 0
    for (epochDay in yesterdayEpoch downTo earliestEpoch) {
        when (evaluatePerfectDay(epochDay, plans, habitLogs, logCursors, segCursors)) {
            DAY_PERFECT -> streak++
            DAY_EMPTY -> Unit
            else -> break
        }
    }
    return streak
}

private fun evaluatePerfectDay(
    epochDay: Int,
    plans: Array<Plan>,
    habitLogs: Array<HabitLog>,
    logCursors: IntArray,
    segCursors: IntArray,
): Int {
    var counted = 0
    for (i in plans.indices) {
        val value = readBackward(habitLogs[i], logCursors, i, epochDay)
        val plan = plans[i]
        val segIndex = plan.retreatSegmentIndex(segCursors[i], epochDay)
        segCursors[i] = segIndex
        if (value == null && !plan.isScheduledWithSegment(epochDay, segIndex)) continue
        counted++
        if (!isComplete(value)) return DAY_IMPERFECT
    }
    return if (counted == 0) DAY_EMPTY else DAY_PERFECT
}

private fun readForward(log: HabitLog, cursors: IntArray, habitIndex: Int, epochDay: Int): Int? {
    var cursor = cursors[habitIndex]
    while (cursor < log.size && log.dayAt(cursor) < epochDay) {
        cursor++
    }
    val value = if (cursor < log.size && log.dayAt(cursor) == epochDay) {
        log.valueAt(cursor++)
    } else {
        null
    }
    cursors[habitIndex] = cursor
    return value
}

private fun readBackward(log: HabitLog, cursors: IntArray, habitIndex: Int, epochDay: Int): Int? {
    var cursor = cursors[habitIndex]
    while (cursor >= 0 && log.dayAt(cursor) > epochDay) {
        cursor--
    }
    val value = if (cursor >= 0 && log.dayAt(cursor) == epochDay) {
        log.valueAt(cursor--)
    } else {
        null
    }
    cursors[habitIndex] = cursor
    return value
}

/**
 * Returns the live perfect-day streak on the day of [view], given [runBefore] consecutive perfect days before it
 * (03b §2.5, T-18).
 */
public fun perfectStreakOn(view: DayView?, runBefore: Int): Int = when {
    view == null || view.totals.due == 0 -> runBefore
    view.totals.isPerfect -> runBefore + 1
    else -> 0
}

/**
 * Derives the streak immediately before the viewed day from [currentStreak] computed as of that day and [value]
 * logged on that day (03b §2.5).
 */
public fun streakBefore(kind: HabitKind, currentStreak: Int, value: Int?): Int = when {
    value == null -> currentStreak
    isSuccess(kind, value) -> maxOf(a = 0, b = currentStreak - 1)
    else -> 0
}

/**
 * Computes the flame count and lit state shown on a habit's Tile for a viewed day (03b §2.5, T-07).
 */
public fun tileStreak(kind: HabitKind, streakBefore: Int, value: Int?): TileStreak = when (kind) {
    HabitKind.AVOID -> when {
        value != null && value >= COMPLETE_VALUE -> TileStreak(count = streakBefore + 1, lit = true)
        value != null && value == 0 -> TileStreak(count = 0, lit = false)
        else -> TileStreak(count = streakBefore, lit = false)
    }

    HabitKind.PERCENT -> if (value != null && value > 0) {
        TileStreak(count = streakBefore + 1, lit = true)
    } else {
        TileStreak(count = streakBefore, lit = false)
    }

    HabitKind.CHECK -> if (value != null && value >= COMPLETE_VALUE) {
        TileStreak(count = streakBefore + 1, lit = true)
    } else {
        TileStreak(count = streakBefore, lit = false)
    }
}
