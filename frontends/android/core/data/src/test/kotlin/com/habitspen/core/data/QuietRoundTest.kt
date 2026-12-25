package com.habitspen.core.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** A round that brings nothing new draws nothing again (`test/quiet_sync_test.dart`). */
public class QuietRoundTest {

    @Test
    public fun `nothing new publishes nothing`(): Unit = syncTest {
        val phone = signedInPhone()
        phone.addHabit("Read")
        moment()
        val shown = phone.snapshot

        moment(3.minutes)
        assertTrue(phone.store.sync.syncNow())

        assertSame(expected = shown, actual = phone.snapshot)
        assertEquals(expected = 0, actual = phone.waiting())
    }

    @Test
    public fun `sending a tick publishes the tick once`(): Unit = syncTest {
        val phone = signedInPhone()
        val habit = phone.addHabit("Read")
        moment()
        phone.store.logEntry(habit.id, habit.startDate, value = 100).saved()
        val ticked = phone.snapshot

        moment(2.minutes)

        assertEquals(expected = 1, actual = account.entries.size)
        assertSame(expected = ticked, actual = phone.snapshot)
    }

    @Test
    public fun `something new publishes`(): Unit = syncTest {
        val phone = signedInPhone()
        val shown = phone.snapshot
        account.put(habitWire(id = uuid(1), name = "Swim", at = clock.millis()))

        moment(1.minutes)

        assertNotSame(illegal = shown, actual = phone.snapshot)
        assertEquals(expected = listOf("Swim"), actual = phone.snapshot.habits.map { it.name })
    }
}
