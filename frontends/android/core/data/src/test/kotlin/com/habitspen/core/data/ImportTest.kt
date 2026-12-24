package com.habitspen.core.data

import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.domain.limits.MAX_ACTIVE_HABITS
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val JOURNAL_CSV = """
    date,journal,body
    2026-12-01,,in the main one
    2026-12-01,Work,in another
""".trimIndent() + "\n"

// A guest whose new records each get an ID of their own, as on a phone.
private suspend fun withImportStore(dispatcher: CoroutineDispatcher, block: suspend (HabitStore) -> Unit) {
    TempHabitsDb.create(io = dispatcher).use { temp ->
        val ids = { UUID.randomUUID().toString() }
        val store = openStore(db = temp.db, writer = dispatcher, clock = backupClock(), idGenerator = ids)
        try {
            store.becomeGuest()
            block(store)
        } finally {
            store.close()
        }
    }
}

/** Taking a file into what is on the phone (04b §5.7). */
public class ImportTest {

    @Test
    public fun `merge adds to what is there, and replace all takes its place`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withImportStore(dispatcher) { store ->
            store.addTestHabit("Keep")
            assertIs<WriteResult.Saved<Unit>>(store.backups.apply(store.picked(HABITS_CSV), ImportMode.MERGE))
            val names = store.requireSnapshot().habits.map { it.name }
            assertEquals(listOf("Keep", "Read"), names.sorted())
            assertTrue("2026-12-01,Read,Morning,check,100,first," in store.habitsCsv())

            assertIs<WriteResult.Saved<Unit>>(store.backups.apply(store.picked(HABITS_CSV), ImportMode.REPLACE_ALL))
            assertEquals(listOf("Read"), store.requireSnapshot().habits.map { it.name })
        }
    }

    @Test
    public fun `the file's main journal joins the phone's`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withImportStore(dispatcher) { store ->
            assertIs<WriteResult.Saved<Unit>>(store.backups.apply(store.picked(JOURNAL_CSV), ImportMode.REPLACE_ALL))
            val first = store.requireSnapshot().journals
            assertEquals(1, first.count { it.isMain })
            assertIs<WriteResult.Saved<Unit>>(store.backups.apply(store.picked(JOURNAL_CSV), ImportMode.MERGE))
            assertEquals(1, store.requireSnapshot().journals.count { it.isMain })
            val written = store.journalCsv()
            assertEquals(2, written.split("in the main one").size - 1)
            assertEquals(2, written.split("in another").size - 1)
        }
    }

    @Test
    public fun `a merge past a limit is refused and the other way can still be tried`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withImportStore(dispatcher) { store ->
            repeat(MAX_ACTIVE_HABITS) { store.addTestHabit("Habit $it") }
            val before = store.savedText()
            val picked = store.picked(HABITS_CSV)
            val refused = assertIs<WriteResult.Refused>(store.backups.apply(picked, ImportMode.MERGE))
            assertEquals(LimitRefusal.ActiveHabits(LimitRefusal.Action.ADD), refused.problem)
            assertEquals(before, store.savedText())
            assertIs<WriteResult.Saved<Unit>>(store.backups.apply(picked, ImportMode.REPLACE_ALL))
            assertEquals(1, store.requireSnapshot().habits.size)
        }
    }

    @Test
    public fun `a restore doesn't take an import, and a picked file is taken once`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withImportStore(dispatcher) { store ->
            val picked = store.picked(HABITS_CSV)
            assertEquals(WriteResult.Gone, store.backups.restore(picked))
            assertIs<WriteResult.Saved<Unit>>(store.backups.apply(picked, ImportMode.MERGE))
            assertEquals(WriteResult.Gone, store.backups.apply(picked, ImportMode.MERGE))
        }
    }
}
