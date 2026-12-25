package com.habitspen.core.data

import com.habitspen.core.database.JournalEntryRow
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.Mood
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val TODAY: LocalDate = LocalDate.of(2026, 6, 30)

/** What the screens read on demand (`stage-c.md §3.2`). Parity: J-03, J-05. */
public class StoreReadsTest {

    @Test
    public fun `rows come newest first, and one without a journal belongs to the main one`() = guest { store ->
        val main = store.requireSnapshot().journals.single().id
        store.put(entry("old", day = TODAY.minusDays(2), at = 30, body = "old", journal = null))
        store.put(entry("early", day = TODAY, at = 10, body = "early"))
        store.put(entry("late", day = TODAY, at = 20, body = "late"))

        val rows = store.reads.journalRows()

        assertEquals(listOf("late", "early", "old"), rows.map { it.id.value })
        assertEquals(main, rows.last().journal)
    }

    @Test
    public fun `a row holds the first 600 characters and tells its tags apart`() = guest { store ->
        val long = "😀".repeat(601)
        store.put(entry("long", day = TODAY, at = 2, body = long))
        store.put(entry("tagged", day = TODAY, at = 1, body = "Walk #Park", tags = """["sun","park"]"""))

        val (cut, tagged) = store.reads.journalRows()

        assertTrue(cut.isCut)
        assertEquals("😀".repeat(600), cut.preview)
        assertFalse(tagged.isCut)
        assertEquals("Walk #Park", tagged.preview)
        assertEquals(listOf("park", "sun"), tagged.tags)
        assertEquals(listOf("sun"), tagged.tagsNotInBody)
    }

    @Test
    public fun `search looks in title, text, question and tags, capitals left out`() = guest { store ->
        store.put(entry("title", at = 4, body = "x", title = "Äpfel picked"))
        store.put(entry("body", at = 3, body = "Ate ÄPFEL today"))
        store.put(entry("prompt", at = 2, body = "x", prompt = "Which äpfel?"))
        store.put(entry("tag", at = 1, body = "x", tags = """["orchard"]"""))

        assertEquals(listOf("title", "body", "prompt"), store.found("  äpfel "))
        assertEquals(listOf("tag"), store.found("#Orch"))
        assertEquals(listOf("tag"), store.found("chard"))
        assertEquals(emptyList<String>(), store.found("pear"))
        assertEquals(listOf("title", "body", "prompt", "tag"), store.found("   "))
        // A search for a tag finds it by any part of its name.
        store.put(entry("inline", at = 0, body = "Out in the #MidSun again"))
        assertEquals(listOf("inline"), store.found("#sun"))
    }

    @Test
    public fun `a search that is given up leaves the reader usable`() = runTest {
        // Real threads: a search can only be given up while it runs on another one.
        Executors.newFixedThreadPool(2).asCoroutineDispatcher().use { threads ->
            TempHabitsDb.create(io = threads).use { temp ->
                val store = openStore(db = temp.db, writer = threads)
                try {
                    store.startGuest().saved()
                    store.seed(5_000)
                    val search = launch(threads) { store.reads.searchJournal("nothing like this") }
                    yield()
                    search.cancelAndJoin()
                    assertTrue(search.isCancelled)
                    assertEquals(5_000, store.reads.journalRows().size)
                } finally {
                    store.close()
                }
            }
        }
    }

    @Test
    public fun `the entries and the notes of one habit, newest first`() = guest { store ->
        val habit = store.addTestHabit("Run")
        store.put(entry("linked", at = 1, body = "a", habit = habit.id.value))
        store.put(entry("other", at = 2, body = "b"))
        store.logEntry(habit.id, TODAY.minusDays(3), value = 100, note = "first").saved()
        store.logEntry(habit.id, TODAY.minusDays(1), value = 100, note = "second").saved()
        store.logEntry(habit.id, TODAY, value = 100, note = "  ").saved()

        assertEquals(listOf("linked"), store.reads.journalEntriesOf(habit.id).map { it.id.value })
        assertEquals(listOf("second", "first"), store.reads.notesOf(habit.id).map { it.note })
        assertNull(store.reads.journalEntry(JournalEntryId("none")))
    }

    @Test
    public fun `mood figures join the moods of the days with their scores`() = guest { store ->
        val habit = store.addTestHabit("Run", startDate = TODAY.minusDays(10))
        store.logEntry(habit.id, TODAY.minusDays(1), value = 100).saved()
        store.put(entry("a", day = TODAY.minusDays(1), at = 2, body = "x", mood = "great"))
        store.put(entry("b", day = TODAY.minusDays(2), at = 1, body = "x", mood = "rough"))
        store.put(entry("c", day = TODAY, at = 3, body = "x", mood = "great"))
        store.put(entry("d", day = TODAY.minusDays(40), at = 1, body = "x", mood = "okay"))

        val figures = store.reads.moodFigures(TODAY, days = 30)

        assertEquals(3, figures.allEntries)
        assertEquals(2, figures.counts[Mood.GREAT])
        assertEquals(0, figures.counts[Mood.OKAY])
        assertEquals(100.0, figures.averages[Mood.GREAT])
        assertEquals(0.0, figures.averages[Mood.ROUGH])
        assertNull(figures.averages[Mood.OKAY])
        assertEquals(1, store.reads.moodFigures(TODAY, days = 0).allEntries)
    }

    @Test
    public fun `5,000 entries are all listed and searched`() = guest { store ->
        store.seed(5_000)

        assertEquals(5_000, store.reads.journalRows().size)
        assertEquals(1, store.reads.searchJournal("number 4321 ").size)
    }

    private fun guest(block: suspend TestScope.(HabitStore) -> Unit) = runTest {
        withStore(StandardTestDispatcher(testScheduler), testClock(TODAY)) { store, _ ->
            store.startGuest().saved()
            block(store)
        }
    }

    private suspend fun HabitStore.found(query: String): List<String> = searchJournal(query).map { it.value }

    private suspend fun HabitStore.searchJournal(query: String) = reads.searchJournal(query)

    private suspend fun HabitStore.put(row: JournalEntryRow) {
        applyTurn { journalEntries.put(row = row, dirty = true) }
    }

    private suspend fun HabitStore.seed(count: Int) {
        applyTurn {
            repeat(count) { number ->
                val row = entry(
                    "e$number",
                    day = TODAY.minusDays((number / 100).toLong()),
                    at = number.toLong(),
                    body = "number $number ",
                )
                journalEntries.put(row = row, dirty = true)
            }
        }
    }

    private fun entry(
        id: String,
        day: LocalDate = TODAY,
        at: Long,
        body: String,
        title: String = "",
        journal: String? = null,
        tags: String = "[]",
        prompt: String = "",
        habit: String? = null,
        mood: String? = null,
    ): JournalEntryRow = JournalEntryRow(
        id = id,
        journalId = journal,
        day = day.toString(),
        entryAt = Instant.ofEpochSecond(at).toEpochMilli(),
        title = title,
        body = body,
        mood = mood,
        tags = tags,
        habitId = habit,
        promptText = prompt,
        updatedAt = 1,
    )
}
