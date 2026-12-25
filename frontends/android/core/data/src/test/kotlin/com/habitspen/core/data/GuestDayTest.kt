package com.habitspen.core.data

import com.habitspen.core.model.ThemeId
import com.habitspen.core.network.HabitsApi
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.minutes

/** A guest's phone never asks any server for anything (GU-01). */
public class GuestDayTest {

    @Test
    public fun `a guest's whole day makes no request`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var asked = 0
        val api = HabitsApi(
            client = lazy {
                asked++
                HabitsApi.httpClient(allowPlainHttp = false)
            },
            clientName = "android/5.0.0",
            allowPlainHttp = false,
            io = dispatcher,
        )
        val day = LocalDate.of(2026, 6, 30)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val server = ServerAccess(api = api, sessions = MemorySessionStore())
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(day), server = server)
            store.sync.appOpened()
            store.startGuest().saved()
            val habit = store.addTestHabit("Read")
            store.logEntry(habit.id, day, value = 100, note = "a chapter").saved()
            store.journal.addEntry(NewJournalEntry(day = day, body = "A good day.")).saved()
            store.settings.set(DeviceSetting.Theme(ThemeId.BLACK)).saved()
            store.restore(store.savedText())
            // Nothing asks by the way either: "Sync now" and a look at the account aren't for a guest.
            assertEquals(expected = false, actual = store.sync.syncNow())
            store.account.refresh()
            assertIs<Answer.No>(store.account.actions.devices())
            advanceTimeBy(5.minutes)
            store.sync.appLeft()
            store.sync.appOpened()
            advanceTimeBy(5.minutes)
            store.close()
        }

        assertEquals(expected = 0, actual = asked)
    }
}
