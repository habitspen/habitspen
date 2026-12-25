package com.habitspen.core.data

import com.habitspen.core.model.Habit
import com.habitspen.core.syncprotocol.EntryWire
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import java.time.Duration
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds

private const val ORDERS = 25
private const val STEPS = 60
private const val HABITS = 4

/**
 * The real sync round and sign-out among ticks, edits and trims, in seeded orders (04c §4.5, SY-01).
 * `WriteGateTest` has the same without a server.
 */
public class RealRoundsTest {

    @Test
    public fun `rounds, ticks, edits and sign-outs in any order leave phone and server the same`(): Unit = runTest {
        for (seed in 1L..ORDERS) SyncWorld(this).use { it.anyOrder(Random(seed), "seed $seed") }
    }

    private suspend fun SyncWorld.anyOrder(random: Random, label: String) {
        val phone = signedInPhone()
        val habits = List(HABITS) { phone.addHabit("Habit $it") }
        moment()
        repeat(STEPS) {
            step(phone, habits, random)
            moment(random.nextInt(900).milliseconds)
        }
        if (phone.snapshot.meta.mode == Mode.SIGNED_OUT) phone.logIn()
        moment()
        phone.store.sync.syncNow()
        moment()

        phone.assertShowsItsFile()
        assertEquals(expected = 0, actual = phone.waiting(), message = label)
        assertEquals(expected = account.habitNames, actual = phone.snapshot.names(), message = label)
        val here = phone.snapshot.logs.flatMap { (habit, log) ->
            GUEST_DAY.datesUntil(GUEST_DAY.plusDays(DAYS)).toList()
                .mapNotNull { day ->
                    log.valueOn(
                        day,
                    )?.let { Triple(first = habit.value, second = "$day", third = it) }
                }
        }
        assertEquals(
            expected = account.entries.filter { !it.deleted }.map(::triple).toSet(),
            actual = here.toSet(),
            message = label,
        )
    }

    private suspend fun SyncWorld.step(phone: SyncWorld.Phone, habits: List<Habit>, random: Random) {
        val habit = habits[random.nextInt(habits.size)].id
        val day = GUEST_DAY.plusDays(random.nextInt(DAYS.toInt()).toLong())
        val value = random.nextInt(101)
        val store = phone.store
        when (random.nextInt(12)) {
            in 0..3 -> background { store.logEntry(habit, day, value) }
            4 -> background { store.logEntry(habit, day, value) }.cancel()
            5 -> background { store.clearEntry(habit, day) }
            6 -> background { store.habits.save(habit, HabitEdit(name = "Edit $value"), GUEST_DAY) }
            7 -> account.put(entryWire(habit = habit.value, day = "$day", value = value, at = clock.millis() + 1))
            8 -> background { store.sync.syncNow() }
            9 -> store.trimMemory()
            10 -> background { store.sync.syncNow() }.cancel()
            else -> if (random.nextInt(3) == 0) signOutAndIn(phone)
        }
        clock.advance(Duration.ofMillis(random.nextInt(50) + 1L))
    }

    private suspend fun SyncWorld.signOutAndIn(phone: SyncWorld.Phone) {
        // What hasn't gone up is lost by signing out, on both sides; the round before it takes it along.
        phone.store.sync.syncNow()
        phone.store.account.signOut()
        phone.logIn()
    }

    private fun SyncWorld.background(block: suspend () -> Unit): Job = scope.backgroundScope.launch { block() }

    private fun triple(row: EntryWire): Triple<String, String, Int> = Triple(
        first = row.habitId,
        second = row.day,
        third = row.value,
    )

    private companion object {
        const val DAYS = 10L
    }
}
