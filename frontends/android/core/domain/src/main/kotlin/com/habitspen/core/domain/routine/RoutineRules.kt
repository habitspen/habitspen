package com.habitspen.core.domain.routine

import com.habitspen.core.domain.scoring.DayItem
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.minuteOfDay
import java.time.LocalTime

private const val COMPLETE_VALUE = 100
private const val MINUTES_PER_DAY = 1_440
private const val MORNING_START_MINUTE = 5 * 60
private const val NOON_MINUTE = 12 * 60
private const val EVENING_START_MINUTE = 18 * 60

private val ICON_CLOCK: IconKey = IconKey("clock")
private val ICON_MOON: IconKey = IconKey("moon")
private val ICON_SUNRISE: IconKey = IconKey("sunrise")
private val ICON_SUN: IconKey = IconKey("sun")

/**
 * Whether a habit needs nothing more on a day for routine timeline and card counts (03b §2.6, §3).
 *
 * Avoid habits count as finished once logged either way (`0` or `100`); check-off and percentage
 * habits must reach `100`.
 */
public fun isFinished(kind: HabitKind, value: Int?): Boolean {
    if (value == null) return false
    return kind == HabitKind.AVOID || value >= COMPLETE_VALUE
}

/**
 * Timeline status marker for a [RoutineStop] on today's schedule (03b §3).
 */
public enum class StopMark {
    /** Neither under way nor next up. */
    NONE,

    /** The latest timed stop whose start time has passed and that still has habits left. */
    NOW,

    /** The next stop still to finish. */
    NEXT,
}

/**
 * One stop on a day's routine timeline (`routine == null` represents the "Other" stop) (03b §3).
 */
public data class RoutineStop(
    /** Live routine for this stop, or null for the "Other" stop of habits without a live routine. */
    val routine: Routine?,
    /** Counted day items belonging to this stop, in Habit order. */
    val items: List<DayItem>,
    /** Timeline badge (`NOW`, `NEXT`, or `NONE`). */
    val mark: StopMark,
    /** True when a later timed stop has already started, or the viewed day is not today. */
    val passed: Boolean,
    /** True for the stop that stands out (`NOW`, or `NEXT` when nothing is under way). */
    val featured: Boolean,
) {
    /** Total habits due in this stop. */
    public val total: Int
        get() = items.size

    /** Number of habits in this stop that are [isFinished]. */
    public val finished: Int
        get() = items.count { isFinished(it.habit.kind, it.value) }

    /** Number of habits remaining in this stop. */
    public val left: Int
        get() = total - finished

    /** True when every habit in this stop is finished. */
    public val complete: Boolean
        get() = left == 0
}

/**
 * Builds the routine timeline for a day from its counted [items] and live [routines] (03b §3).
 *
 * [routines] must arrive in stored order (`position`, `name`). [minute] is minutes since midnight
 * when viewing today, or `null` for any other day.
 */
public fun routineTimeline(items: List<DayItem>, routines: List<Routine>, minute: Int?): List<RoutineStop> {
    val buckets = assignItemsToBuckets(items, routines)
    val timedRoutines = routines
        .filter { it.time != null && buckets.byRoutine[it.id].orEmpty().isNotEmpty() }
        .sortedBy { it.time?.start?.minuteOfDay }
    val untimedRoutines = routines
        .filter { it.time == null && buckets.byRoutine[it.id].orEmpty().isNotEmpty() }

    val timedRaw = timedRoutines.map { routine -> RawStop(routine, buckets.byRoutine[routine.id].orEmpty()) }
    val restRaw = buildList {
        for (routine in untimedRoutines) {
            add(RawStop(routine, buckets.byRoutine[routine.id].orEmpty()))
        }
        if (buckets.other.isNotEmpty()) {
            add(RawStop(routine = null, items = buckets.other))
        }
    }

    return when {
        minute == null -> (timedRaw + restRaw).map { it.toStop(mark = StopMark.NONE, passed = true, featured = false) }

        timedRaw.isEmpty() -> markUntimedTimeline(restRaw)

        else -> markTimedTimeline(timedRaw, minute) +
            restRaw.map { it.toStop(mark = StopMark.NONE, passed = false, featured = false) }
    }
}

/**
 * Orders [routines] for display across Tiles, the Habit page, the habit editor, and Today's cards:
 * routines with a start time by start minute (ties keep their given order), then untimed routines
 * in their given order (03b §3).
 */
public fun inDayOrder(routines: List<Routine>): List<Routine> {
    val timed = routines
        .filter { it.time != null }
        .sortedBy { it.time?.start?.minuteOfDay }
    val untimed = routines.filter { it.time == null }
    return timed + untimed
}

/**
 * Index in [routines] (in day order) of the routine whose time it is at [minute] (minutes since
 * midnight, today only), for Today's "Current" pill (03b §3).
 *
 * Restricts candidates to [due] IDs when non-null and at least one matches; otherwise all routines
 * count. Returns `null` when no counted routine has a start time.
 */
public fun currentRoutineIndex(routines: List<Routine>, minute: Int, due: Set<RoutineId>? = null): Int? {
    val filtered = routines.indices.filter { due == null || routines[it].id in due }
    val pool = filtered.ifEmpty { routines.indices.toList() }
    val timed = pool.filter { routines[it].time != null }
    if (timed.isEmpty()) return null

    fun startOf(index: Int): Int = checkNotNull(routines[index].time) {
        "Timed routine at index $index lost its time"
    }.start.minuteOfDay

    val running = timed.filter { runsAt(routines[it], minute) }
    val upcoming = timed.filter { startOf(it) > minute }

    return pickBest(running) { a, b -> startOf(a) > startOf(b) }
        ?: pickBest(upcoming) { a, b -> startOf(a) < startOf(b) }
        ?: pickBest(timed) { a, b -> startOf(a) > startOf(b) }
}

/**
 * Duration in whole minutes between [RoutineTime.start] and [RoutineTime.end], wrapping overnight
 * windows (`end < start`) by 1,440 minutes (03b §3).
 *
 * Returns `null` when [time] is null, [RoutineTime.end] is null, or start and end are equal.
 */
public fun routineDurationMinutes(time: RoutineTime?): Int? {
    val end = time?.end ?: return null
    val diff = end.minuteOfDay - time.start.minuteOfDay
    return when {
        diff == 0 -> null
        diff < 0 -> diff + MINUTES_PER_DAY
        else -> diff
    }
}

/**
 * Returns the first [ColorKey] in [colors] not used by any routine in [routines], or [ColorKey.GRAY]
 * (the app accent) once every colour in [colors] is taken (03b §3).
 */
public fun freeColor(routines: List<Routine>, colors: List<ColorKey>): ColorKey {
    val taken = routines.mapTo(HashSet(routines.size)) { it.color }
    return colors.firstOrNull { it !in taken } ?: ColorKey.GRAY
}

/**
 * Picks the automatic routine icon from a start time of day (03b §3):
 * `null` → `clock`; before 05:00 or from 18:00 → `moon`; before 12:00 → `sunrise`; else `sun`.
 */
public fun autoRoutineIcon(start: LocalTime?): IconKey {
    if (start == null) return ICON_CLOCK
    val minute = start.minuteOfDay
    return when {
        minute < MORNING_START_MINUTE || minute >= EVENING_START_MINUTE -> ICON_MOON
        minute < NOON_MINUTE -> ICON_SUNRISE
        else -> ICON_SUN
    }
}

/**
 * Resolves the icon drawn for [routine]: its explicit icon when it is one of the 20 routine icons,
 * otherwise [autoRoutineIcon] for its start time (03b §3).
 */
public fun resolveRoutineIcon(routine: Routine): IconKey =
    if (routine.icon.isRoutineIcon) routine.icon else autoRoutineIcon(routine.time?.start)

private class RoutineBuckets(val byRoutine: Map<RoutineId, List<DayItem>>, val other: List<DayItem>)

private class RawStop(val routine: Routine?, val items: List<DayItem>) {
    val complete: Boolean = items.all { isFinished(it.habit.kind, it.value) }
    val startMinute: Int? = routine?.time?.start?.minuteOfDay

    fun toStop(mark: StopMark, passed: Boolean, featured: Boolean): RoutineStop = RoutineStop(
        routine = routine,
        items = items,
        mark = mark,
        passed = passed,
        featured = featured,
    )
}

private fun assignItemsToBuckets(items: List<DayItem>, routines: List<Routine>): RoutineBuckets {
    val byRoutine = LinkedHashMap<RoutineId, MutableList<DayItem>>(routines.size)
    for (routine in routines) {
        byRoutine[routine.id] = ArrayList()
    }
    val other = ArrayList<DayItem>()
    for (item in items) {
        val targets = item.habit.routineIds.mapNotNull { byRoutine[it] }
        if (targets.isEmpty()) {
            other.add(item)
        } else {
            for (target in targets) {
                target.add(item)
            }
        }
    }
    return RoutineBuckets(byRoutine = byRoutine.mapValues { it.value.toList() }, other = other.toList())
}

private fun markUntimedTimeline(stops: List<RawStop>): List<RoutineStop> {
    val nextIndex = stops.indexOfFirst { !it.complete }
    return stops.mapIndexed { index, stop ->
        val isNext = index == nextIndex
        stop.toStop(
            mark = if (isNext) StopMark.NEXT else StopMark.NONE,
            passed = false,
            featured = isNext,
        )
    }
}

private fun markTimedTimeline(timed: List<RawStop>, minute: Int): List<RoutineStop> {
    val current = timed.indexOfLast { stop ->
        val start = stop.startMinute
        start != null && start <= minute
    }
    val nextIndex = ((current + 1) until timed.size).firstOrNull { !timed[it].complete } ?: -1
    val nextFeatured = current < 0 || timed[current].complete

    return timed.mapIndexed { index, stop ->
        val passed = index < current
        val isNow = index == current && !stop.complete
        val isNext = index == nextIndex
        val mark = when {
            isNow -> StopMark.NOW
            isNext -> StopMark.NEXT
            else -> StopMark.NONE
        }
        val featured = isNow || (isNext && nextFeatured)
        stop.toStop(mark = mark, passed = passed, featured = featured)
    }
}

private fun runsAt(routine: Routine, minute: Int): Boolean {
    val time = routine.time ?: return false
    val start = time.start.minuteOfDay
    if (start > minute) return false
    val end = time.end?.minuteOfDay
    if (end == null || end == start || end < start) return true
    return minute < end
}

private fun pickBest(candidates: List<Int>, better: (Int, Int) -> Boolean): Int? {
    var pick: Int? = null
    for (candidate in candidates) {
        if (pick == null || better(candidate, pick)) {
            pick = candidate
        }
    }
    return pick
}
