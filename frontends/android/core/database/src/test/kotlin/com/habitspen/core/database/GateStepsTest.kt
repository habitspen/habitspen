package com.habitspen.core.database

import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.LocalDate
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Verifies [WriteGate] atomicity under failures and cancellations at every lifecycle hook
 * (lock taken, begun, each statement, prepared, committed, published) plus `exclusive` turns
 * and `epoch` advancement (04c §4.5, ADR 0009, Gate 1 C3). Parity: SY-01.
 */
public class GateStepsTest {

    /** SY-01. A thrown observer after COMMIT must not prevent publication. */
    @Test
    public fun `post-commit failure still publishes the committed rows in either kind of turn`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        for (exclusive in listOf(false, true)) {
            TempHabitsDb.open(dispatcher).use { temp ->
                var published = emptyList<String>()
                val gate = gateWithHook(
                    db = temp.db,
                    dispatcher = dispatcher,
                    step = HookStep.COMMITTED,
                    action = { error("Stopped after commit") },
                    onPublish = { published = it },
                )
                assertFailsWith<IllegalStateException> {
                    if (exclusive) {
                        gate.exclusive { tx { habits.put(sampleHabit("h"), dirty = true) } }
                    } else {
                        gate.turn { habits.put(sampleHabit("h"), dirty = true) }
                    }
                }
                assertEquals(listOf("h"), temp.db.readOnReader { habits().items.map { it.id.value } })
                assertEquals(listOf("h"), published)
            }
        }
    }

    /** SY-01. Error handling must also be main-safe for callers in a ViewModel. */
    @Test
    public fun `failed writes inspect storage off the caller thread`() = runTest {
        val caller = Thread.currentThread()
        val checks = mutableListOf<Thread>()
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { io ->
            TempHabitsDb.open(io) {
                checks.add(Thread.currentThread())
                Long.MAX_VALUE
            }.use { temp ->
                checks.clear()
                val gate = temp.gate(io)
                val failure = GateResult.Failed(OpenProblem.Io)
                assertEquals(failure, gate.tryTurn { failStatement(temp.db) })
                assertEquals(failure, gate.tryExclusive { tx { failStatement(temp.db) } })
                assertEquals(2, checks.size)
                assertTrue(checks.none { it == caller })
            }
        }
    }

    /** SY-01. A failed snapshot read after an exclusive commit must not be repeated automatically. */
    @Test
    public fun `exclusive readback failure is reported once and retains the committed row`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(dispatcher).use { temp ->
            var attempts = 0
            val gate = temp.gate {
                attempts++
                failStatement(temp.db)
                null
            }
            val result = gate.tryExclusive { tx { habits.put(sampleHabit("h"), dirty = true) } }
            assertEquals(GateResult.Failed(OpenProblem.Io), result)
            assertEquals(listOf("h"), temp.db.readOnReader { habits().items.map { it.id.value } })
            assertEquals(1, attempts)
        }
    }

    private fun failStatement(db: HabitsDb) {
        db.activeWriterCache.execOneShot { it.prepare("SELECT * FROM missing_table") }
    }

    private val day: LocalDate = LocalDate.of(2026, 12, 22)

    private enum class HookStep {
        LOCK_TAKEN,
        BEGUN,
        FIRST_STATEMENT,
        SECOND_STATEMENT,
        PREPARED,
        COMMITTED,
        PUBLISHED,
    }

    @Test
    public fun `throwing at any pre-commit step rolls back and publishes nothing`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val preCommitSteps = listOf(
            HookStep.LOCK_TAKEN,
            HookStep.BEGUN,
            HookStep.FIRST_STATEMENT,
            HookStep.SECOND_STATEMENT,
            HookStep.PREPARED,
        )
        for (step in preCommitSteps) {
            TempHabitsDb.open(io = dispatcher).use { temp ->
                var publishedHabitIds: List<String> = emptyList()
                val gate = gateWithHook(
                    db = temp.db,
                    dispatcher = dispatcher,
                    step = step,
                    action = { throw IllegalStateException("Injected failure at $step") },
                    onPublish = { ids -> publishedHabitIds = ids },
                )

                assertFailsWith<IllegalStateException> {
                    gate.turn {
                        habits.put(sampleHabit("h1"), dirty = true)
                        habits.put(sampleHabit("h2"), dirty = true)
                    }
                }

                val onDisk = temp.db.readOnReader { habits().items.map { it.id.value } }
                assertEquals(emptyList<String>(), onDisk, "DB must roll back on failure at $step")
                assertEquals(onDisk, publishedHabitIds, "Published snapshot must agree with DB at $step")
            }
        }
    }

    @Test
    public fun `cancelling the job at any step leaves file and published snapshot in agreement`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        for (step in HookStep.entries) {
            TempHabitsDb.open(io = dispatcher).use { temp ->
                var publishedHabitIds: List<String> = emptyList()
                var jobToCancel: kotlinx.coroutines.Job? = null
                val gate = gateWithHook(
                    db = temp.db,
                    dispatcher = dispatcher,
                    step = step,
                    action = { jobToCancel?.cancel(CancellationException("Cancel at $step")) },
                    onPublish = { ids -> publishedHabitIds = ids },
                )

                val job = launch(dispatcher) {
                    gate.turn {
                        habits.put(sampleHabit("h1"), dirty = true)
                        habits.put(sampleHabit("h2"), dirty = true)
                    }
                }
                jobToCancel = job
                advanceUntilIdle()

                val onDisk = temp.db.readOnReader { habits().items.map { it.id.value } }
                assertEquals(
                    onDisk,
                    publishedHabitIds,
                    "DB ($onDisk) and published snapshot ($publishedHabitIds) disagreed on cancel at $step",
                )
                assertEquals(listOf("h1", "h2"), onDisk, "NonCancellable turn must complete atomically at $step")
            }
        }
    }

    @Test
    public fun `cancelling a waiter before it acquires the gate writes and publishes nothing`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            var publishedHabitIds: List<String> = emptyList()
            val gate = WriteGate(temp.db, dispatcher) { changeSet ->
                if (changeSet.isEmpty) {
                    null
                } else {
                    val ids = habits().items.map { it.id.value }
                    val publish: () -> Unit = { publishedHabitIds = ids }
                    publish
                }
            }
            val enteredExclusive = CompletableDeferred<Unit>()
            val releaseExclusive = CompletableDeferred<Unit>()

            val holder = launch(dispatcher) {
                gate.exclusive {
                    enteredExclusive.complete(Unit)
                    releaseExclusive.await()
                }
            }
            advanceUntilIdle()
            enteredExclusive.await()

            val waiter = launch(dispatcher) {
                gate.turn {
                    habits.put(sampleHabit("should-not-write"), dirty = true)
                }
            }
            advanceUntilIdle()
            waiter.cancel()
            releaseExclusive.complete(Unit)
            advanceUntilIdle()
            holder.join()

            val onDisk = temp.db.readOnReader { habits().items.map { it.id.value } }
            assertEquals(emptyList<String>(), onDisk)
            assertEquals(emptyList<String>(), publishedHabitIds)
        }
    }

    @Test
    public fun `exclusive publishes once across transactions, bumps epoch, and agrees on error`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            val publishHistory = ArrayList<List<String>>()
            val gate = WriteGate(temp.db, dispatcher) { changeSet ->
                if (changeSet.isEmpty) {
                    null
                } else {
                    val ids = habits().items.map { it.id.value }
                    val publish: () -> Unit = { publishHistory.add(ids) }
                    publish
                }
            }

            assertEquals(0L, gate.epoch)
            gate.exclusive {
                assertEquals(1L, bumpEpoch())
                tx { habits.put(sampleHabit("h1"), dirty = true) }
                tx { habits.put(sampleHabit("h2"), dirty = true) }
                shrinkMemory()
                assertTrue(publishHistory.isEmpty(), "exclusive must publish only once at the end")
            }
            assertEquals(1L, gate.epoch)
            assertEquals(listOf(listOf("h1", "h2")), publishHistory)

            // Failure after tx committed inside exclusive still publishes committed state in finally.
            assertFailsWith<IllegalStateException> {
                gate.exclusive {
                    tx { habits.put(sampleHabit("h3"), dirty = true) }
                    error("Boom after tx commit")
                }
            }
            val onDisk = temp.db.readOnReader { habits().items.map { it.id.value } }
            assertEquals(listOf("h1", "h2", "h3"), onDisk)
            assertEquals(onDisk, publishHistory.last())

            // withoutTransaction runs under the gate without opening a SQLite tx.
            val computed = gate.withoutTransaction { 42 }
            assertEquals(42, computed)
        }
    }

    private fun gateWithHook(
        db: HabitsDb,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
        step: HookStep,
        action: () -> Unit,
        onPublish: (List<String>) -> Unit,
    ): WriteGate {
        var statementCount = 0
        val hooks = GateHooks(
            onLockTaken = triggerOn(target = HookStep.LOCK_TAKEN, active = step, action = action),
            onBegun = triggerOn(target = HookStep.BEGUN, active = step, action = action),
            onStatement = {
                statementCount++
                val isFirst = step == HookStep.FIRST_STATEMENT && statementCount == 1
                val isSecond = step == HookStep.SECOND_STATEMENT && statementCount == 2
                if (isFirst || isSecond) action()
            },
            onPrepared = triggerOn(target = HookStep.PREPARED, active = step, action = action),
            onCommitted = triggerOn(target = HookStep.COMMITTED, active = step, action = action),
            onPublished = triggerOn(target = HookStep.PUBLISHED, active = step, action = action),
        )
        return WriteGate(
            db = db,
            writer = dispatcher,
            prepare = { changeSet ->
                if (changeSet.isEmpty) {
                    null
                } else {
                    val ids = habits().items.map { it.id.value }
                    val publish: () -> Unit = { onPublish(ids) }
                    publish
                }
            },
            hooks = hooks,
        )
    }

    private fun triggerOn(target: HookStep, active: HookStep, action: () -> Unit): () -> Unit = {
        if (active == target) action()
    }

    private fun sampleHabit(id: String): Habit = Habit(
        id = HabitId(id),
        name = "Habit $id",
        kind = HabitKind.CHECK,
        startDate = day,
        schedule = listOf(ScheduleSegment(day, WeekdayMask.EVERY_DAY)),
        updatedAt = 100L,
    )
}
