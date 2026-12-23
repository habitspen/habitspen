package com.habitspen.core.data

import com.habitspen.core.database.ChangeSet
import com.habitspen.core.database.DayNoteRow
import com.habitspen.core.database.EntryRow
import com.habitspen.core.database.ExclusiveTurn
import com.habitspen.core.database.GateResult
import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.database.OpenResult
import com.habitspen.core.database.SnapshotReads
import com.habitspen.core.database.WriteGate
import com.habitspen.core.database.WriteTx
import com.habitspen.core.database.toEntry
import com.habitspen.core.database.toHabit
import com.habitspen.core.domain.limits.checkNewHabit
import com.habitspen.core.domain.limits.nextPosition
import com.habitspen.core.domain.limits.nextStamp
import com.habitspen.core.model.DayNote
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

private const val MAX_ENTRY_VALUE = 100

/**
 * Single writer and owner of the in-memory [Snapshot] and [Figures] cache (02 §5.2, 04 §7–§9,
 * stage-a.md §2.4).
 *
 * Every mutation runs sequentially behind [WriteGate] on [writer]; on-demand note reads use
 * [HabitsDb]'s separate reader connection.
 */
public class HabitStore internal constructor(
    private val db: HabitsDb,
    private val clock: Clock,
    writer: CoroutineDispatcher,
    figureBudgetBytes: Long,
    figuresHooks: FiguresHooks,
    private val idGenerator: () -> String,
    private val stepHooks: StoreStepHooks,
) {
    /** Creates the process-wide [HabitStore] over [db]. */
    public constructor(
        db: HabitsDb,
        clock: Clock,
        writer: CoroutineDispatcher,
        figureBudgetBytes: Long,
    ) : this(
        db = db,
        clock = clock,
        writer = writer,
        figureBudgetBytes = figureBudgetBytes,
        figuresHooks = FiguresHooks(),
        idGenerator = { UUID.randomUUID().toString() },
        stepHooks = StoreStepHooks(),
    )

    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + writer)
    private val openingInFlight = AtomicBoolean(false)
    private val mutableState = MutableStateFlow<StoreState>(StoreState.Opening)

    @Volatile
    private var currentSnapshot: Snapshot? = null

    internal val figures: Figures = Figures(budgetBytes = figureBudgetBytes, hooks = figuresHooks)

    private val gate: WriteGate = WriteGate(db = db, writer = writer) { changeSet ->
        preparePublication(changeSet)
    }

    /** Live lifecycle state and latest immutable [Snapshot]. */
    public val state: StateFlow<StoreState> = mutableState.asStateFlow()

    /** Per-device settings writer sharing this store's [WriteGate] (`stage-b.md §9.1`). */
    public val settings: DeviceSettings = DeviceSettings(gate = gate)

    internal val epoch: Long
        get() = gate.epoch

    /**
     * Starts opening `habits.db` in the store's own scope and returns immediately.
     * Does nothing while already opening or when [StoreState.Ready]; **Try again** calls it too.
     */
    public fun open() {
        if (mutableState.value is StoreState.Ready) return
        if (!openingInFlight.compareAndSet(false, true)) return
        mutableState.value = StoreState.Opening
        scope.launch {
            try {
                openInternal()
            } finally {
                openingInFlight.set(false)
            }
        }
    }

    /**
     * Switches a signed-out phone into guest mode: wipes old rows while keeping device settings,
     * and in the same transaction sets `welcome_seen = 1`, `mode = guest`, and creates the main
     * journal (stage-a.md §2.4). Does nothing unless currently signed out.
     */
    public suspend fun startGuest(): WriteResult<Unit> = changeMode {
        if (read { meta(MetaKey.MODE) } == MODE_GUEST) {
            skipPublish()
            return@changeMode WriteResult.Saved(Unit)
        }
        if (!hasValidRecoveryState()) return@changeMode WriteResult.Failed(OpenProblem.Corrupt)
        performStartGuest(clock = clock, idGenerator = idGenerator, stepHooks = stepHooks)
        markReload()
        WriteResult.Saved(Unit)
    }

    /**
     * Creates and persists a new habit after checking [checkNewHabit] (`ActiveHabits(ADD)` then
     * `Habits`), trimming name and description, assigning next position (≤ 100,000), and stamping
     * it unsent (stage-a.md §2.4).
     */
    public suspend fun addHabit(new: NewHabit): WriteResult<Habit> = gate.tryTurn {
        val existing = reads.habits().items
        val activeCount = existing.count { !it.isArchived }
        val refusal = checkNewHabit(activeHabits = activeCount, liveHabits = existing.size)
        if (refusal != null) {
            return@tryTurn WriteResult.Refused(refusal)
        }
        val habit = Habit(
            id = HabitId(idGenerator()),
            name = new.name.trimWhiteSpace(),
            kind = new.kind,
            startDate = new.startDate,
            schedule = listOf(ScheduleSegment(start = new.startDate, weekdays = new.weekdays)),
            routineIds = new.routineIds.distinct(),
            groupId = new.groupId,
            description = new.description.trimWhiteSpace(),
            importance = new.importance,
            reminderTime = new.reminderTime,
            color = new.color,
            icon = new.icon,
            tileSize = new.tileSize,
            position = nextPosition(existing.map { it.position }),
            archivedOn = null,
            updatedAt = nextStamp(nowMs = clock.millis(), previous = null),
        )
        habits.put(habit = habit, dirty = true)
        WriteResult.Saved(habit)
    }.toWriteResult()

    /**
     * Logs [value] (clamped to `0..100`; check-off and avoid store `100` for `>= 100`, else `0`)
     * for [habit] on [day]. A null [note] preserves any existing note. Returns [WriteResult.Gone]
     * without writing if [habit] was deleted. Never refused for a limit (stage-a.md §2.4).
     */
    public suspend fun logEntry(habit: HabitId, day: LocalDate, value: Int, note: String? = null): WriteResult<Entry> =
        gate.tryTurn {
            val storedHabit = habits.findRow(habit)?.toHabit() ?: return@tryTurn WriteResult.Gone
            val storedEntry = entries.findRow(habit, day)
            val keptNote = if (storedEntry == null || storedEntry.deleted) "" else storedEntry.note
            val clamped = value.coerceIn(minimumValue = 0, maximumValue = MAX_ENTRY_VALUE)
            val normalized = normalizeLoggedValue(storedHabit.kind, clamped)
            val entry = Entry(
                habitId = habit,
                day = day,
                value = normalized,
                note = note ?: keptNote,
                updatedAt = nextStamp(nowMs = clock.millis(), previous = storedEntry?.updatedAt),
            )
            entries.put(entry = entry, dirty = true)
            WriteResult.Saved(entry)
        }.toWriteResult()

    /**
     * Clears the logged entry for [habit] on [day], returning the previously stored entry for Undo.
     * Writes and publishes nothing when nothing was logged; returns [WriteResult.Gone] if [habit]
     * no longer exists (stage-a.md §2.4).
     */
    public suspend fun clearEntry(habit: HabitId, day: LocalDate): WriteResult<Entry?> = gate.tryTurn {
        habits.findRow(habit)?.toHabit() ?: return@tryTurn WriteResult.Gone
        val stored = entries.findRow(habit, day)?.toEntry() ?: return@tryTurn WriteResult.Saved(null)
        val stamp = nextStamp(nowMs = clock.millis(), previous = stored.updatedAt)
        entries.put(row = EntryRow.deletion(habitId = habit, day = day, updatedAt = stamp), dirty = true)
        WriteResult.Saved(stored)
    }.toWriteResult()

    /**
     * Saves a trimmed note for [day], or records a deletion when [note] trims to empty.
     * Does nothing when [note] trims to empty and no live note is stored (stage-a.md §2.4).
     */
    public suspend fun setDayNote(day: LocalDate, note: String): WriteResult<DayNote?> = gate.tryTurn {
        val stored = dayNotes.findRow(day)
        val trimmed = note.trimWhiteSpace()
        if (trimmed.isEmpty() && (stored == null || stored.deleted)) {
            return@tryTurn WriteResult.Saved(null)
        }
        val stamp = nextStamp(nowMs = clock.millis(), previous = stored?.updatedAt)
        if (trimmed.isEmpty()) {
            dayNotes.put(row = DayNoteRow.deletion(day = day, updatedAt = stamp), dirty = true)
            WriteResult.Saved(null)
        } else {
            val saved = DayNote(day = day, note = trimmed, updatedAt = stamp)
            dayNotes.put(dayNote = saved, dirty = true)
            WriteResult.Saved(saved)
        }
    }.toWriteResult()

    /** Reads the live day note for [day] on the reader connection, or null if absent. */
    public suspend fun dayNote(day: LocalDate): DayNote? = db.dayNote(day)

    /** Reads the note of one live entry for [habit] on [day] on the reader connection, or null. */
    public suspend fun entryNote(habit: HabitId, day: LocalDate): String? = db.entryNote(habit, day)

    /**
     * Wipes all 9 tables in Flutter's order while keeping device settings, checkpoints and vacuums
     * `habits.db`, and publishes an empty snapshot (04 §7, 04c §3, stage-a.md §2.4).
     */
    public suspend fun wipe(reason: WipeReason): WriteResult<Unit> = changeMode {
        verifyWipeAllowed(reason)
        performWipe(reason, stepHooks)
        markReload()
        WriteResult.Saved(Unit)
    }

    /**
     * Drops derived [Figures] and shrinks SQLite page caches without publishing a new snapshot or
     * dropping data (04 §9, SH-16). Runs in the store's own scope.
     */
    public fun trimMemory() {
        scope.launch {
            trimMemoryNow()
        }
    }

    /** Cancels the store's background scope. */
    public fun close() {
        scope.cancel()
    }

    internal suspend fun trimMemoryNow() {
        gate.tryExclusive {
            figures.trim()
            if (db.isOpen) {
                shrinkMemory()
            }
            skipPublish()
        }
    }

    internal suspend fun <T> applyTurn(block: WriteTx.() -> T): GateResult<T> = gate.tryTurn(block)

    private suspend fun changeMode(block: suspend ExclusiveTurn.() -> WriteResult<Unit>): WriteResult<Unit> {
        val result = gate.tryExclusive(block).toWriteResult()
        if (result is WriteResult.Failed) {
            mutableState.value = StoreState.CannotOpen(result.problem)
        }
        return result
    }

    private suspend fun openInternal() {
        val result = gate.tryExclusive {
            when (val opened = open()) {
                is OpenResult.CannotOpen -> {
                    skipPublish()
                    mutableState.value = StoreState.CannotOpen(opened.problem)
                    return@tryExclusive
                }

                is OpenResult.Ready -> Unit
            }
            if (!hasValidRecoveryState()) {
                skipPublish()
                mutableState.value = StoreState.CannotOpen(OpenProblem.Corrupt)
                return@tryExclusive
            }
            finishPendingWipeOrVacuum()
            ensureGuestDefaults(clock = clock, idGenerator = idGenerator)
            markReload()
        }
        if (result is GateResult.Failed) {
            mutableState.value = StoreState.CannotOpen(result.problem)
        }
    }

    private fun normalizeLoggedValue(kind: HabitKind, clamped: Int): Int = when (kind) {
        HabitKind.PERCENT -> clamped
        HabitKind.CHECK, HabitKind.AVOID -> if (clamped >= MAX_ENTRY_VALUE) MAX_ENTRY_VALUE else 0
    }

    private fun SnapshotReads.preparePublication(changeSet: ChangeSet): (() -> Unit)? {
        val prepared = prepareNextSnapshot(
            previous = currentSnapshot,
            changeSet = changeSet,
            figures = figures,
            clock = clock,
        ) ?: return null
        return {
            if (prepared.dropAllFigures) {
                figures.onReload(prepared.snapshot.revision)
            } else {
                figures.applyPatch(
                    nextRevision = prepared.snapshot.revision,
                    changeSet = changeSet,
                    patchedHabitStats = prepared.patchedHabitStats,
                )
            }
            currentSnapshot = prepared.snapshot
            mutableState.value = StoreState.Ready(prepared.snapshot)
        }
    }

    private fun <T> GateResult<WriteResult<T>>.toWriteResult(): WriteResult<T> = when (this) {
        is GateResult.Ok -> value
        is GateResult.Failed -> WriteResult.Failed(problem)
    }
}
