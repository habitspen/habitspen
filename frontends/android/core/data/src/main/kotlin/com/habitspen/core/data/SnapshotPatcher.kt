package com.habitspen.core.data

import com.habitspen.core.database.ChangeSet
import com.habitspen.core.database.EntryKey
import com.habitspen.core.database.EntryValueRow
import com.habitspen.core.database.SnapshotReads
import com.habitspen.core.domain.scoring.HabitLog
import com.habitspen.core.domain.scoring.HabitStats
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import java.time.Clock
import java.time.LocalDate

internal const val MAX_INCREMENTAL_VALUE_CHANGES: Int = 64

internal data class PreparedSnapshot(
    val snapshot: Snapshot,
    val dropAllFigures: Boolean,
    val patchedHabitStats: Map<LocalDate, Map<HabitId, HabitStats>>,
)

internal fun SnapshotReads.prepareNextSnapshot(
    previous: Snapshot?,
    changeSet: ChangeSet,
    figures: Figures,
    clock: Clock,
    signIn: SignIn,
): PreparedSnapshot? {
    if (changeSet.isEmpty && previous != null) return null
    val recountSkipped = changeSet.habitsChanged && (previous?.diagnostics?.skippedRows ?: 0) > 0
    if (previous == null || changeSet.reload || recountSkipped) {
        return loadFullSnapshot(previous = previous, figures = figures, clock = clock, signIn = signIn)
    }
    return patchSnapshot(previous = previous, changeSet = changeSet, figures = figures, clock = clock, signIn = signIn)
}

private fun SnapshotReads.loadFullSnapshot(
    previous: Snapshot?,
    figures: Figures,
    clock: Clock,
    signIn: SignIn,
): PreparedSnapshot {
    val loadedHabits = habits()
    // In a function of its own, so the rows are let go before anything else is read.
    val loadedLogs = loadLogs()
    val snapshot = Snapshot(
        data = SnapshotData(
            revision = (previous?.revision ?: 0L) + 1L,
            notesRevision = (previous?.notesRevision ?: 0L) + 1L,
            journalRevision = (previous?.journalRevision ?: 0L) + 1L,
            habits = loadedHabits.items,
            routines = routines(),
            groups = groups(),
            journals = journals(),
            prompts = prompts(),
            logs = loadedLogs.byHabit,
            meta = parseStoreMeta(allMeta(), signIn),
            diagnostics = StoreDiagnostics(skippedRows = loadedHabits.skippedRows + loadedLogs.skippedRows),
            notedDays = notedEntries(),
        ),
        figures = figures,
        clock = clock,
    )
    return PreparedSnapshot(snapshot = snapshot, dropAllFigures = true, patchedHabitStats = emptyMap())
}

private class LoadedLogs(val byHabit: Map<HabitId, HabitLog>, val skippedRows: Int)

private fun SnapshotReads.loadLogs(): LoadedLogs {
    val loaded = entryValues()
    return LoadedLogs(byHabit = buildLogsMap(loaded.items), skippedRows = loaded.skippedRows)
}

private fun SnapshotReads.patchSnapshot(
    previous: Snapshot,
    changeSet: ChangeSet,
    figures: Figures,
    clock: Clock,
    signIn: SignIn,
): PreparedSnapshot {
    val nextSnapshot = buildPatchedSnapshot(previous, changeSet, figures, clock, signIn)
    val dropAllFigures = requiresFullFigureDrop(changeSet)
    val patchedStats = if (dropAllFigures || changeSet.valueChanges.isEmpty()) {
        emptyMap()
    } else {
        recomputeAffectedHabitStats(
            habits = nextSnapshot.habits,
            logs = nextSnapshot.logs,
            valueChanges = changeSet.valueChanges,
            figures = figures,
        )
    }
    return PreparedSnapshot(
        snapshot = nextSnapshot,
        dropAllFigures = dropAllFigures,
        patchedHabitStats = patchedStats,
    )
}

private fun SnapshotReads.buildPatchedSnapshot(
    previous: Snapshot,
    changeSet: ChangeSet,
    figures: Figures,
    clock: Clock,
    signIn: SignIn,
): Snapshot {
    val loadedHabits = if (changeSet.habitsChanged) habits() else null
    val nextLogs = updateLogs(previous.logs, changeSet)
    val nextNotedDays = updateNotedDays(previous.notedDays, changeSet)
    val nextNotesRev = nextRevisionIf(
        current = previous.notesRevision,
        changed = changeSet.entryNotesChanged || changeSet.dayNotesChanged,
    )
    val nextJournalRev = nextRevisionIf(previous.journalRevision, journalChanged(changeSet))
    return Snapshot(
        data = SnapshotData(
            revision = previous.revision + 1L,
            notesRevision = nextNotesRev,
            journalRevision = nextJournalRev,
            habits = loadedHabits?.items ?: previous.habits,
            routines = if (changeSet.routinesChanged) routines() else previous.routines,
            groups = if (changeSet.groupsChanged) groups() else previous.groups,
            journals = if (changeSet.journalsChanged) journals() else previous.journals,
            prompts = if (changeSet.promptsChanged) prompts() else previous.prompts,
            logs = nextLogs,
            meta = if (changeSet.metaChanges.isNotEmpty()) parseStoreMeta(allMeta(), signIn) else previous.meta,
            diagnostics = StoreDiagnostics(skippedRows = loadedHabits?.skippedRows ?: previous.diagnostics.skippedRows),
            notedDays = nextNotedDays,
        ),
        figures = figures,
        clock = clock,
    )
}

private fun requiresFullFigureDrop(changeSet: ChangeSet): Boolean = changeSet.habitsChanged ||
    changeSet.routinesChanged ||
    changeSet.groupsChanged ||
    changeSet.valueChanges.size > MAX_INCREMENTAL_VALUE_CHANGES

private fun journalChanged(changeSet: ChangeSet): Boolean =
    changeSet.journalsChanged || changeSet.promptsChanged || changeSet.journalEntriesChanged

private fun nextRevisionIf(current: Long, changed: Boolean): Long = if (changed) current + 1L else current

private fun SnapshotReads.updateLogs(
    previousLogs: Map<HabitId, HabitLog>,
    changeSet: ChangeSet,
): Map<HabitId, HabitLog> {
    if (changeSet.valueChanges.isEmpty()) return previousLogs
    return if (changeSet.valueChanges.size <= MAX_INCREMENTAL_VALUE_CHANGES) {
        patchLogsIncremental(previousLogs, changeSet.valueChanges)
    } else {
        reloadAffectedLogs(previousLogs, changeSet.valueChanges)
    }
}

private fun SnapshotReads.patchLogsIncremental(
    previousLogs: Map<HabitId, HabitLog>,
    changes: Set<EntryKey>,
): Map<HabitId, HabitLog> {
    val updated = HashMap(previousLogs)
    for (key in changes) {
        val liveValue = entry(habitId = key.habitId, day = key.day)?.value
        val nextLog = (updated[key.habitId] ?: HabitLog.EMPTY).with(key.day, liveValue)
        if (nextLog.firstDay == null) {
            updated.remove(key.habitId)
        } else {
            updated[key.habitId] = nextLog
        }
    }
    return updated.toMap()
}

private fun SnapshotReads.reloadAffectedLogs(
    previousLogs: Map<HabitId, HabitLog>,
    changes: Set<EntryKey>,
): Map<HabitId, HabitLog> {
    val updated = HashMap(previousLogs)
    val affectedHabits = changes.mapTo(HashSet()) { it.habitId }
    for (habitId in affectedHabits) {
        val rows = entryValuesForHabit(habitId).items
        if (rows.isEmpty()) {
            updated.remove(habitId)
        } else {
            val byDay = HashMap<LocalDate, Int>(rows.size)
            for (row in rows) {
                byDay[row.day] = row.value
            }
            updated[habitId] = HabitLog.of(byDay)
        }
    }
    return updated.toMap()
}

private fun SnapshotReads.updateNotedDays(
    previousNoted: Map<LocalDate, Set<HabitId>>,
    changeSet: ChangeSet,
): Map<LocalDate, Set<HabitId>> {
    if (!changeSet.entryNotesChanged) return previousNoted
    val totalChanged = changeSet.valueChanges.size + changeSet.noteOnlyChanges.size
    if (totalChanged > MAX_INCREMENTAL_VALUE_CHANGES) return notedEntries()
    val affectedDays = LinkedHashSet<LocalDate>(totalChanged)
    for (key in changeSet.valueChanges) {
        affectedDays.add(key.day)
    }
    for (key in changeSet.noteOnlyChanges) {
        affectedDays.add(key.day)
    }
    val updated = HashMap(previousNoted)
    for (day in affectedDays) {
        val ids = habitsWithNoteOn(day)
        if (ids.isEmpty()) {
            updated.remove(day)
        } else {
            updated[day] = ids
        }
    }
    return updated.toMap()
}

private fun recomputeAffectedHabitStats(
    habits: List<Habit>,
    logs: Map<HabitId, HabitLog>,
    valueChanges: Set<EntryKey>,
    figures: Figures,
): Map<LocalDate, Map<HabitId, HabitStats>> {
    val keptDays = figures.cachedHabitStatsDays()
    if (keptDays.isEmpty()) return emptyMap()
    val habitsById = habits.associateBy { it.id }
    val out = LinkedHashMap<LocalDate, Map<HabitId, HabitStats>>()
    for (today in keptDays) {
        val affectedHabits = LinkedHashSet<HabitId>()
        for (change in valueChanges) {
            if (!change.day.isAfter(today)) {
                affectedHabits.add(change.habitId)
            }
        }
        val dayUpdates = computeDayStatsUpdates(affectedHabits, habitsById, logs, today, figures)
        if (dayUpdates.isNotEmpty()) {
            out[today] = dayUpdates
        }
    }
    return out.toMap()
}

private fun computeDayStatsUpdates(
    affectedHabits: Set<HabitId>,
    habitsById: Map<HabitId, Habit>,
    logs: Map<HabitId, HabitLog>,
    today: LocalDate,
    figures: Figures,
): Map<HabitId, HabitStats> {
    if (affectedHabits.isEmpty()) return emptyMap()
    val dayUpdates = LinkedHashMap<HabitId, HabitStats>(affectedHabits.size)
    for (habitId in affectedHabits) {
        val habit = habitsById[habitId] ?: continue
        dayUpdates[habitId] = figures.computeHabitStatsForPatch(
            habit = habit,
            log = logs[habitId] ?: HabitLog.EMPTY,
            today = today,
        )
    }
    return dayUpdates.toMap()
}

private fun buildLogsMap(rows: List<EntryValueRow>): Map<HabitId, HabitLog> {
    if (rows.isEmpty()) return emptyMap()
    val grouped = HashMap<HabitId, HashMap<LocalDate, Int>>()
    for (row in rows) {
        grouped.getOrPut(row.habitId) { HashMap() }[row.day] = row.value
    }
    val out = HashMap<HabitId, HabitLog>(grouped.size)
    for ((habitId, byDay) in grouped) {
        out[habitId] = HabitLog.of(byDay)
    }
    return out.toMap()
}
