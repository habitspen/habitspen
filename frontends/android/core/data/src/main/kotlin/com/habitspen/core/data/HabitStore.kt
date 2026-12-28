package com.habitspen.core.data

import com.habitspen.core.database.ChangeSet
import com.habitspen.core.database.DayNoteRow
import com.habitspen.core.database.EntryRow
import com.habitspen.core.database.GateResult
import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.database.OpenResult
import com.habitspen.core.database.SnapshotReads
import com.habitspen.core.database.WriteGate
import com.habitspen.core.database.WriteTx
import com.habitspen.core.database.toEntry
import com.habitspen.core.database.toHabit
import com.habitspen.core.domain.limits.nextStamp
import com.habitspen.core.model.DayNote
import com.habitspen.core.model.Entry
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration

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
    backupFiles: BackupFiles,
    server: ServerAccess,
    inside: StoreInside,
) {
    /** Creates the process-wide [HabitStore] over [db]. */
    public constructor(
        db: HabitsDb,
        clock: Clock,
        writer: CoroutineDispatcher,
        figureBudgetBytes: Long,
        backupFiles: BackupFiles,
        server: ServerAccess,
    ) : this(
        db = db,
        clock = clock,
        writer = writer,
        figureBudgetBytes = figureBudgetBytes,
        backupFiles = backupFiles,
        server = server,
        inside = StoreInside(),
    )

    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + writer)
    private val hooks = inside.hooks
    private val idGenerator = inside.idGenerator
    private val openingInFlight = AtomicBoolean(false)
    private val mutableState = MutableStateFlow<StoreState>(StoreState.Opening)

    @Volatile
    private var currentSnapshot: Snapshot? = null

    internal val figures: Figures = Figures(budgetBytes = figureBudgetBytes, hooks = hooks.figures)

    private val commits = MutableStateFlow(0L)
    private val publishing = Publishing(clock)
    private val sessions = Sessions(server.sessions)

    internal val gate: WriteGate = WriteGate(db = db, writer = writer) { changeSet ->
        preparePublication(changeSet)
    }

    // Reason: modes is only used once the store is made.
    @Suppress("PropertyUsedBeforeDeclaration")
    private val engine = SyncEngine(
        scope = scope,
        parts = RoundParts(
            db = db,
            gate = gate,
            api = server.api,
            sessions = sessions,
            publishing = publishing,
            clock = clock,
            newId = idGenerator,
        ),
        afterAChange = inside.syncAfterAChange,
        onRefused = { session, accountDeleted -> modes.refused(session, accountDeleted) },
    )

    // Reason: backups is only used once the store is made.
    @Suppress("PropertyUsedBeforeDeclaration")
    private val modes: ModeChanges = ModeChanges(
        gate = gate,
        sessions = sessions,
        engine = engine,
        parts = ModeParts(
            clock = clock,
            newId = idGenerator,
            steps = hooks.steps,
            cleanUp = { backups.cleanUp() },
            onBroken = { mutableState.value = StoreState.CannotOpen(it) },
        ),
    )

    /** Live lifecycle state and latest immutable [Snapshot]. */
    public val state: StateFlow<StoreState> = mutableState.asStateFlow()

    /** Per-device settings writer sharing this store's [WriteGate] (`stage-b.md §9.1`). */
    public val settings: DeviceSettings = DeviceSettings(gate = gate)

    /** Adding, editing, archiving, deleting and arranging habits (`stage-b.md §9.1`). */
    public val habits: HabitWrites = HabitWrites(gate = gate, clock = clock, newId = idGenerator)

    /** Adding, editing and deleting routines (`stage-b.md §9.1`). */
    public val routines: RoutineWrites = RoutineWrites(gate = gate, clock = clock, newId = idGenerator)

    /** Adding, renaming, deleting, ordering and filling Groups (`stage-b.md §9.1`). */
    public val groups: GroupWrites = GroupWrites(gate = gate, clock = clock, newId = idGenerator)

    /** Journals, their entries and the person's own prompts (`stage-c.md §3.2`). */
    public val journal: JournalWrites = JournalWrites(gate = gate, clock = clock, newId = idGenerator)

    /** What screens read on demand: entry texts, notes and the mood figures (`stage-c.md §3.2`). */
    public val reads: StoreReads = StoreReads(db = db, snapshot = { currentSnapshot })

    /** Backup files, CSV files and imports (`stage-c.md §3.3`). */
    public val backups: Backups = Backups(
        db = db,
        gate = gate,
        clock = clock,
        files = backupFiles,
        idGenerator = idGenerator,
        hooks = hooks.backup,
        account = AccountImport(api = server.api, sessions = sessions, modes = modes, engine = engine),
    )

    /** Logging in and out, and what a server is asked about an account (`stage-e.md §3.1`). */
    public val account: AccountDoor = AccountDoor(
        AccountParts(api = server.api, sessions = sessions, modes = modes, db = db, scope = scope),
    )

    /** The sync of an account's phone (`stage-e.md §3.1`). */
    public val sync: SyncDoor = SyncDoor(engine = engine, scope = scope, db = db, commits = commits)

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
     * journal (stage-a.md §2.4). Does nothing on a guest's phone.
     *
     * [WriteResult.Gone] is the answer, and nothing changes, when the phone still holds a guest's
     * data on its way into an account: ask with [AccountDoor.unfinishedMove] first, and come back
     * with [evenIfMoveUnfinished] when the person chose to delete it (choice C14).
     */
    public suspend fun startGuest(evenIfMoveUnfinished: Boolean = false): WriteResult<Unit> =
        modes.startGuest(evenIfMoveUnfinished)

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
    public suspend fun wipe(reason: WipeReason): WriteResult<Unit> = modes.wipe(reason)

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
            backups.cleanUp()
            ensureGuestDefaults(clock = clock, idGenerator = idGenerator)
            sessions.recover(this)
            markReload()
            engine.resume()
        }
        if (result is GateResult.Failed) {
            mutableState.value = StoreState.CannotOpen(result.problem)
        }
    }

    private fun normalizeLoggedValue(kind: HabitKind, clamped: Int): Int = when (kind) {
        HabitKind.PERCENT -> clamped
        HabitKind.CHECK, HabitKind.AVOID -> if (clamped >= MAX_ENTRY_VALUE) MAX_ENTRY_VALUE else 0
    }

    // Reason: the engine, which writes through the gate, is only used once the store is made.
    @Suppress("PropertyUsedBeforeDeclaration")
    private fun SnapshotReads.preparePublication(changeSet: ChangeSet): () -> Unit {
        val writer = publishing.takeWriter()
        val due = publishing.due(writer, changeSet)
        val prepared = due?.let {
            prepareNextSnapshot(
                previous = currentSnapshot,
                changeSet = it,
                figures = figures,
                clock = clock,
                signIn = SignIn(isThere = sessions.current != null, ended = sessions.ended),
            )
        }
        return {
            if (due == null) publishing.keep(changeSet)
            if (due != null && prepared != null) publish(prepared, due)
            commits.update { it + 1 }
            if (writer == Writing.PERSON && changeSet.holdsRecords()) engine.changed()
        }
    }

    private fun publish(prepared: PreparedSnapshot, changeSet: ChangeSet) {
        if (prepared.dropAllFigures) {
            figures.onReload(prepared.snapshot.revision)
        } else {
            figures.applyPatch(
                nextRevision = prepared.snapshot.revision,
                changeSet = changeSet,
                patchedHabitStats = prepared.patchedHabitStats,
            )
        }
        publishing.published()
        currentSnapshot = prepared.snapshot
        mutableState.value = StoreState.Ready(prepared.snapshot)
    }
}

/** What only tests set differently. */
internal class StoreInside(
    val idGenerator: () -> String = { UUID.randomUUID().toString() },
    val hooks: StoreHooks = StoreHooks(),
    val syncAfterAChange: Duration = AFTER_A_CHANGE,
)
