package com.habitspen.app.trial

import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Mode
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.StoreState
import com.habitspen.core.domain.limits.MAX_ACTIVE_HABITS
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val TEST_BUDGET_BYTES = 8L * 1024L * 1024L

/**
 * Verifies [TrialViewModel]: auto guest start, add, tick, percentage stepping, stepping back a day,
 * streak updates, clearing a day, and displaying limit refusal class names (stage-a.md §3 A7).
 */
class TrialViewModelTest {

    private val dispatcher: TestDispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUpMainDispatcher() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDownMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun `add four habits, tick three for 75_0, tick fourth for 100_0, step back and tick for streak 2`() =
        runTest(dispatcher) {
            withTrialVm(this) { store, vm ->
                val ready = assertIs<StoreState.Ready>(store.state.value)
                assertEquals(Mode.GUEST, ready.snapshot.meta.mode)

                for (name in listOf("Read", "Walk", "Water", "Stretch")) {
                    vm.onEvent(TrialEvent.DraftNameChanged(name))
                    vm.onEvent(TrialEvent.AddHabit)
                }
                advanceUntilIdle()
                assertEquals(4, vm.state.value.habits.size)
                assertEquals(0.0, vm.state.value.score)

                val habits = vm.state.value.habits
                for (row in habits.take(3)) {
                    vm.onEvent(TrialEvent.TickHabit(row.id))
                }
                advanceUntilIdle()
                assertEquals(75.0, vm.state.value.score)
                assertEquals(3, vm.state.value.complete)
                assertEquals(4, vm.state.value.due)
                assertEquals(0, vm.state.value.perfectStreak)

                vm.onEvent(TrialEvent.TickHabit(habits[3].id))
                advanceUntilIdle()
                assertEquals(100.0, vm.state.value.score)
                assertEquals(4, vm.state.value.complete)
                assertEquals(1, vm.state.value.perfectStreak)
                assertTrue(vm.state.value.habits.all { it.streak == 1 })

                vm.onEvent(TrialEvent.PreviousDay)
                advanceUntilIdle()
                assertTrue(vm.state.value.canGoNext)
                assertNull(vm.state.value.score)

                vm.onEvent(TrialEvent.TickHabit(habits[0].id))
                advanceUntilIdle()
                assertEquals(100.0, vm.state.value.score)
                assertEquals(1, vm.state.value.habits.first().streak)

                vm.onEvent(TrialEvent.NextDay)
                advanceUntilIdle()
                assertFalse(vm.state.value.canGoNext)
                assertEquals(2, vm.state.value.habits.first().streak)
                assertEquals(2, vm.state.value.perfectStreak)
            }
        }

    @Test
    fun `percentage habit steps by 10 and wraps to 0, avoid ticks to 100, clear removes entry`() = runTest(dispatcher) {
        withTrialVm(this) { _, vm ->
            vm.onEvent(TrialEvent.CycleKind)
            advanceUntilIdle()
            assertEquals(HabitKind.PERCENT, vm.state.value.draftKind)
            vm.onEvent(TrialEvent.DraftNameChanged("Study"))
            vm.onEvent(TrialEvent.AddHabit)
            advanceUntilIdle()

            vm.onEvent(TrialEvent.CycleKind)
            advanceUntilIdle()
            assertEquals(HabitKind.AVOID, vm.state.value.draftKind)
            vm.onEvent(TrialEvent.DraftNameChanged("No sugar"))
            vm.onEvent(TrialEvent.AddHabit)
            advanceUntilIdle()

            val studyId = vm.state.value.habits[0].id
            val avoidId = vm.state.value.habits[1].id

            for (expected in listOf(10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 0)) {
                vm.onEvent(TrialEvent.TickHabit(studyId))
                advanceUntilIdle()
                assertEquals(expected, vm.state.value.habits[0].value)
            }

            vm.onEvent(TrialEvent.TickHabit(avoidId))
            advanceUntilIdle()
            assertEquals(100, vm.state.value.habits[1].value)

            vm.onEvent(TrialEvent.ClearHabit(avoidId))
            advanceUntilIdle()
            assertNull(vm.state.value.habits[1].value)

            val todayLabel = vm.state.value.dateLabel
            vm.onEvent(TrialEvent.NextDay)
            advanceUntilIdle()
            assertEquals(todayLabel, vm.state.value.dateLabel)
            assertFalse(vm.state.value.canGoNext)
        }
    }

    @Test
    fun `refusal displays the refusal class name`() = runTest(dispatcher) {
        withTrialVm(this) { store, vm ->
            val today = LocalDate.of(2026, 12, 23)
            repeat(MAX_ACTIVE_HABITS) { i ->
                store.habits.add(NewHabit("H$i", HabitKind.CHECK, WeekdayMask.EVERY_DAY, today))
            }
            advanceUntilIdle()

            vm.onEvent(TrialEvent.DraftNameChanged("Over limit"))
            vm.onEvent(TrialEvent.AddHabit)
            advanceUntilIdle()

            assertEquals("ActiveHabits", vm.state.value.refusalText)
        }
    }

    /** SY-01. These events arrive before the writer has returned to the screen. */
    @Test
    fun `rapid percentage taps and clear run in tap order`() = runTest(dispatcher) {
        withTrialVm(this) { _, vm ->
            vm.onEvent(TrialEvent.CycleKind)
            vm.onEvent(TrialEvent.DraftNameChanged("Study"))
            vm.onEvent(TrialEvent.AddHabit)
            advanceUntilIdle()
            val id = vm.state.value.habits.single().id
            repeat(3) { vm.onEvent(TrialEvent.TickHabit(id)) }
            advanceUntilIdle()
            assertEquals(30, vm.state.value.habits.single().value)
            vm.onEvent(TrialEvent.ClearHabit(id))
            vm.onEvent(TrialEvent.TickHabit(id))
            advanceUntilIdle()
            assertEquals(10, vm.state.value.habits.single().value)
        }
    }

    /** SY-01. A pending save belongs to the submitted draft only. */
    @Test
    fun `adding twice cannot duplicate a submission or erase the next draft`() = runTest(dispatcher) {
        withTrialVm(this) { _, vm ->
            vm.onEvent(TrialEvent.DraftNameChanged("Walk"))
            repeat(2) { vm.onEvent(TrialEvent.AddHabit) }
            vm.onEvent(TrialEvent.DraftNameChanged("Water"))
            advanceUntilIdle()
            assertEquals(listOf("Walk"), vm.state.value.habits.map { it.name })
            assertEquals("Water", vm.state.value.draftName)
        }
    }

    /** SH-20. The trial screen must use the same typing cap as the editor. */
    @Test
    fun `new habit name stops at sixty code points without splitting emoji`() = runTest(dispatcher) {
        withTrialVm(this) { _, vm ->
            val allowed = "A".repeat(59) + "🍊"
            vm.onEvent(TrialEvent.DraftNameChanged(allowed + "oops"))
            vm.onEvent(TrialEvent.AddHabit)
            advanceUntilIdle()
            assertEquals(allowed, vm.state.value.habits.single().name)
        }
    }

    /** SH-16. A draft edit alone must not ask the snapshot to walk every streak again. */
    @Test
    fun `typing a name leaves the current day figures alone`() = runTest(dispatcher) {
        val clock = object : Clock() {
            var reads = 0

            override fun getZone(): ZoneId = ZoneOffset.UTC

            override fun withZone(zone: ZoneId): Clock = MutableClock(initialZone = zone)

            override fun instant(): Instant {
                reads++
                return MutableClock.DEFAULT_INSTANT
            }
        }
        withTrialVm(this, clock) { _, vm ->
            val before = clock.reads
            vm.onEvent(TrialEvent.DraftNameChanged("A"))
            advanceUntilIdle()
            assertEquals("A", vm.state.value.draftName)
            assertEquals(before, clock.reads)
        }
    }

    private suspend fun withTrialVm(
        scope: TestScope,
        storeClock: Clock? = null,
        block: suspend (HabitStore, TrialViewModel) -> Unit,
    ) {
        val today = LocalDate.of(2026, 12, 23)
        val clock = MutableClock(date = today, zone = ZoneOffset.UTC)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = HabitStore(
                db = temp.db,
                clock = storeClock ?: clock,
                writer = dispatcher,
                figureBudgetBytes = TEST_BUDGET_BYTES,
            )
            try {
                store.open()
                store.state.first { it is StoreState.Ready }
                val vm = TrialViewModel(store = store, clock = clock, default = dispatcher)
                val collectJob = scope.backgroundScope.launch(dispatcher) { vm.state.collect() }
                scope.advanceUntilIdle()
                try {
                    block(store, vm)
                } finally {
                    collectJob.cancel()
                    scope.advanceUntilIdle()
                }
            } finally {
                store.close()
            }
        }
    }
}
