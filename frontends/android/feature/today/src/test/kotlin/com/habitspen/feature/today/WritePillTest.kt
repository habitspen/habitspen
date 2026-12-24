package com.habitspen.feature.today

import com.habitspen.core.data.NewJournalEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** The count on **Write about today** (T-15). */
class WritePillTest {

    @BeforeEach
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterEach
    fun resetMain() {
        Dispatchers.resetMain()
    }

    /** T-15. */
    @Test
    fun `the pill counts the entries of the day shown, and counts again after a change`() = today {
        store.journal.addEntry(NewJournalEntry(day = DAY, body = "one"))
        store.journal.addEntry(NewJournalEntry(day = DAY.minusDays(1), body = "yesterday"))
        settle()
        assertEquals(expected = 1, actual = state.entries)

        store.journal.addEntry(NewJournalEntry(day = DAY, body = "two"))
        settle()
        assertEquals(expected = 2, actual = state.entries)

        send(TodayEvent.PickDay(DAY.minusDays(1)))
        assertEquals(expected = 1, actual = state.entries)

        send(TodayEvent.PickDay(DAY.minusDays(2)))
        assertEquals(expected = 0, actual = state.entries)
    }
}
