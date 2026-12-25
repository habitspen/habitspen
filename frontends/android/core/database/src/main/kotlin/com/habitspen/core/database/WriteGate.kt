package com.habitspen.core.database

import androidx.sqlite.SQLiteException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Outcome of a [WriteGate] operation that converts SQLite failures into [OpenProblem] at the
 * `:core:database` boundary (02b §3.5 rule 3, 04 §2).
 */
public sealed interface GateResult<out T> {
    /** The turn succeeded and returned [value]. */
    public data class Ok<out T>(
        /** Result produced by the turn block. */
        val value: T,
    ) : GateResult<T>

    /** SQLite failed. An exclusive turn may already have committed earlier transactions. */
    public data class Failed(
        /** Classified disk, corruption, or I/O problem. */
        val problem: OpenProblem,
    ) : GateResult<Nothing>
}

/**
 * Serializes every write transaction and snapshot publication behind one [Mutex]
 * (04c §4, ADR 0009).
 *
 * Transaction bodies passed to [turn] or [ExclusiveTurn.tx] cannot suspend, ensuring no second
 * writer can interleave on the writer connection and the on-disk file always agrees with what
 * was published.
 */
public class WriteGate internal constructor(
    private val db: HabitsDb,
    private val writer: CoroutineDispatcher,
    private val prepare: SnapshotReads.(ChangeSet) -> (() -> Unit)?,
    private val hooks: GateHooks,
) {
    /** Creates a production [WriteGate] over [db] running transactions on [writer]. */
    public constructor(
        db: HabitsDb,
        writer: CoroutineDispatcher,
        prepare: SnapshotReads.(ChangeSet) -> (() -> Unit)?,
    ) : this(db = db, writer = writer, prepare = prepare, hooks = GateHooks())

    private val mutex = Mutex()

    @Volatile
    private var currentEpoch: Long = 0L

    /** Monotonic epoch incremented on account/wipe/restore boundaries (04c §4.4). */
    public val epoch: Long
        get() = currentEpoch

    /**
     * Runs one atomic `BEGIN IMMEDIATE ... COMMIT` write transaction followed by snapshot
     * preparation and publication, without releasing the gate in between (04c §4.1).
     */
    public suspend fun <T> turn(block: WriteTx.() -> T): T = mutex.withLock {
        withContext(writer + NonCancellable) {
            hooks.onLockTaken()
            var committed = false
            var publish: (() -> Unit)? = null
            val result: T
            try {
                db.beginOnWriter(immediate = true)
                hooks.onBegun()
                val builder = ChangeSetBuilder()
                val tx = WriteTx(
                    cache = db.activeWriterCache,
                    changes = builder,
                    onStatement = hooks.onStatement,
                )
                result = tx.block()
                val changeSet = builder.build()
                publish = db.writerReads.prepare(changeSet)
                hooks.onPrepared()
                db.commitOnWriter()
                committed = true
            } finally {
                if (!committed) {
                    db.rollbackIfActiveOnWriter()
                }
            }
            publishCommitted(publish)
            result
        }
    }

    /**
     * Holds the gate across multiple transactions and suspending steps (open, wipe, restore,
     * account change) and publishes once at the end (04c §4.1).
     */
    public suspend fun <T> exclusive(block: suspend ExclusiveTurn.() -> T): T = mutex.withLock {
        withContext(writer) {
            val turn = ExclusiveTurn(
                db = db,
                writer = writer,
                hooks = hooks,
                incrementEpoch = {
                    currentEpoch++
                    currentEpoch
                },
            )
            try {
                turn.block()
            } finally {
                withContext(NonCancellable) {
                    publishExclusiveOnWriter(turn)
                }
            }
        }
    }

    /**
     * Runs [turn] and converts any [SQLiteException] into [GateResult.Failed] via
     * [HabitsDb.classifyFailure] (02b §3.5 rule 3, 04 §2).
     */
    public suspend fun <T> tryTurn(block: WriteTx.() -> T): GateResult<T> = try {
        GateResult.Ok(turn(block))
    } catch (_: SQLiteException) {
        withContext(writer) { GateResult.Failed(db.classifyFailure()) }
    }

    /**
     * Runs [exclusive] and converts any [SQLiteException] into [GateResult.Failed] via
     * [HabitsDb.classifyFailure] (02b §3.5 rule 3, 04c §4.1).
     */
    public suspend fun <T> tryExclusive(block: suspend ExclusiveTurn.() -> T): GateResult<T> = try {
        GateResult.Ok(exclusive(block))
    } catch (_: SQLiteException) {
        withContext(writer) { GateResult.Failed(db.classifyFailure()) }
    }

    /**
     * Runs [block] on [writer] while holding the gate without opening a SQLite transaction
     * (used by `trimMemory()`, 04c §4.3).
     */
    public suspend fun <T> withoutTransaction(block: () -> T): T = mutex.withLock {
        withContext(writer + NonCancellable) {
            block()
        }
    }

    private fun publishExclusiveOnWriter(turn: ExclusiveTurn) {
        if (!db.isOpen || turn.isPublishSkipped) return
        val changeSet = turn.accumulatedChangeSet
        if (changeSet.isEmpty) return
        var committed = false
        var publish: (() -> Unit)? = null
        try {
            db.beginOnWriter(immediate = false)
            publish = db.writerReads.prepare(changeSet)
            hooks.onPrepared()
            db.commitOnWriter()
            committed = true
        } finally {
            if (!committed) {
                db.rollbackIfActiveOnWriter()
            }
        }
        publishCommitted(publish)
    }

    private fun publishCommitted(publish: (() -> Unit)?) {
        try {
            hooks.onCommitted()
        } finally {
            publish?.invoke()
            hooks.onPublished()
        }
    }
}

/**
 * Multi-step exclusive turn scope handed out only by [WriteGate.exclusive] (04c §4.1).
 */
public class ExclusiveTurn internal constructor(
    private val db: HabitsDb,
    private val writer: CoroutineDispatcher,
    private val hooks: GateHooks,
    private val incrementEpoch: () -> Long,
) {
    private var changeSet: ChangeSet = ChangeSet.EMPTY
    private var publishSkipped: Boolean = false

    internal val accumulatedChangeSet: ChangeSet
        get() = changeSet

    internal val isPublishSkipped: Boolean
        get() = publishSkipped

    /** Opens or creates `habits.db` on the writer dispatcher. */
    public suspend fun open(): OpenResult = withContext(writer + NonCancellable) {
        db.openOnWriter()
    }

    /** Runs one `BEGIN IMMEDIATE ... COMMIT` transaction whose changes accumulate for publication. */
    public suspend fun <R> tx(block: WriteTx.() -> R): R = withContext(writer + NonCancellable) {
        var committed = false
        val result: R
        val builder = ChangeSetBuilder()
        try {
            db.beginOnWriter(immediate = true)
            hooks.onBegun()
            val txScope = WriteTx(
                cache = db.activeWriterCache,
                changes = builder,
                onStatement = hooks.onStatement,
            )
            result = txScope.block()
            db.commitOnWriter()
            committed = true
        } finally {
            if (!committed) {
                db.rollbackIfActiveOnWriter()
            }
        }
        changeSet = changeSet.plus(builder.build())
        result
    }

    // Attaching and letting go of the stage happen on the writer, outside any transaction.
    internal suspend fun attach(file: File) {
        withContext(writer + NonCancellable) { db.attachOnWriter(file) }
    }

    internal suspend fun detach() {
        withContext(writer + NonCancellable) { db.detachOnWriter() }
    }

    /** Executes a read block on the writer connection without modifying data. */
    public suspend fun <R> read(block: SnapshotReads.() -> R): R = withContext(writer) {
        db.writerReads.block()
    }

    /**
     * Takes the reader's lock (gate -> reader order) and runs `PRAGMA wal_checkpoint(TRUNCATE)`,
     * `VACUUM`, `PRAGMA wal_checkpoint(TRUNCATE)` on the writer connection (04 §7 step 2).
     */
    public suspend fun checkpointAndVacuum(): OpenProblem? = db.checkpointAndVacuumOnWriter(writer)

    /**
     * Takes the reader's lock (gate -> reader order) and runs `PRAGMA wal_checkpoint(TRUNCATE)`
     * so the `-wal` file shrinks to 0 bytes after clearing wipe bookkeeping (04 §7).
     */
    public suspend fun checkpointTruncate(): OpenProblem? = db.checkpointTruncateOnWriter(writer)

    /** Runs `PRAGMA shrink_memory` on both writer and reader connections (04 §9). */
    public suspend fun shrinkMemory() {
        db.shrinkMemoryOnBoth(writer)
    }

    /** Advances [WriteGate.epoch] inside the gate (04c §4.4). */
    public fun bumpEpoch(): Long = incrementEpoch()

    /** Marks the end-of-turn publication as a full snapshot reload. */
    public fun markReload() {
        changeSet = changeSet.plus(ChangeSet.RELOAD)
    }

    /** Marks the settings as changed: whose phone this is isn't kept in `habits.db` alone. */
    public fun markMetaChanged() {
        changeSet = changeSet.plus(ChangeSet(metaChanges = setOf(MetaKey.MODE)))
    }

    /** Suppresses snapshot publication at the end of this turn (e.g. after [OpenResult.CannotOpen]). */
    public fun skipPublish() {
        publishSkipped = true
    }
}

internal class GateHooks(
    val onLockTaken: () -> Unit = {},
    val onBegun: () -> Unit = {},
    val onStatement: () -> Unit = {},
    val onPrepared: () -> Unit = {},
    val onCommitted: () -> Unit = {},
    val onPublished: () -> Unit = {},
)
