package com.habitspen.core.data

import com.habitspen.core.database.HabitsDb
import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.domain.limits.MAX_JOURNALS
import com.habitspen.core.domain.limits.MAX_JOURNALS_STORED
import com.habitspen.core.domain.limits.MAX_JOURNAL_ENTRIES_PER_DAY
import com.habitspen.core.domain.limits.MAX_PROMPTS
import com.habitspen.core.domain.limits.MAX_PROMPT_TEXT
import com.habitspen.core.domain.limits.TextField
import com.habitspen.core.domain.limits.TextProblem
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val TODAY: LocalDate = LocalDate.of(2026, 6, 30)
private val YESTERDAY: LocalDate = TODAY.minusDays(1)

/** The journal's writes against Flutter's `repository_test.dart`, over a real file. Parity: J-01, J-02, SH-20. */
public class JournalWritesTest {

    @Test
    public fun `an entry goes to the main journal, trimmed, with the tags of its text`() = journalTest { store, clock ->
        val main = store.requireSnapshot().journals.single()
        val before = store.requireSnapshot().journalRevision

        val entry = store.journal.addEntry(
            NewJournalEntry(
                day = TODAY,
                body = "  Ran far #Sport \n",
                title = " Morning ",
                mood = Mood.GREAT,
                tags = listOf("Legs", "sport"),
                promptText = "q".repeat(MAX_PROMPT_TEXT + 5),
                link = JournalLink.ToHabit(HabitId("gone")),
            ),
        ).saved()

        assertEquals(main.id, entry.journalId)
        assertEquals("Ran far #Sport", entry.body)
        assertEquals("Morning", entry.title)
        assertEquals(listOf("sport", "legs"), entry.tags)
        assertEquals(MAX_PROMPT_TEXT, entry.promptText.length)
        assertNull(entry.link)
        assertEquals("", entry.sourceLabel)
        assertEquals(clock.millis(), entry.entryAt.toEpochMilli())
        assertEquals(before + 1, store.requireSnapshot().journalRevision)
        assertEquals(entry, store.reads.journalEntry(entry.id))
    }

    @Test
    public fun `an empty text and a long title are refused`() = journalTest { store, _ ->
        assertEquals(
            TextProblem.Empty(TextField.ENTRY_BODY),
            store.journal.addEntry(NewJournalEntry(day = TODAY, body = " \n ")).refusedWith(),
        )
        assertTrue(
            store.journal.addEntry(NewJournalEntry(day = TODAY, body = "a", title = "t".repeat(121)))
                .refusedWith() is TextProblem.TooLong,
        )
        assertEquals(0, store.reads.journalRows().size)
    }

    @Test
    public fun `editing keeps the time it was written and moves it as asked`() = journalTest { store, clock ->
        val habit = store.addTestHabit("Run")
        val work = store.journal.addJournal("Work", PaletteColor.BLUE).saved()
        val entry = store.journal.addEntry(
            NewJournalEntry(day = TODAY, body = "one", link = JournalLink.ToHabit(habit.id)),
        ).saved()
        clock.setEpochMillis(clock.millis() + 60_000)

        val edited = store.journal.saveEntry(
            entry.id,
            JournalEntryEdit(
                day = Change(YESTERDAY),
                body = Change("two #late"),
                journal = Change(work.id),
                mood = Change(Mood.LOW),
                tags = Change(emptyList()),
            ),
        ).saved()

        assertEquals(entry.entryAt, edited.entryAt)
        assertEquals(YESTERDAY, edited.day)
        assertEquals(work.id, edited.journalId)
        assertEquals(listOf("late"), edited.tags)
        assertEquals(JournalLink.ToHabit(habit.id), edited.link)
        assertTrue(edited.updatedAt > entry.updatedAt)

        val unchanged = store.requireSnapshot()
        assertEquals(edited, store.journal.saveEntry(entry.id, JournalEntryEdit()).saved())
        assertSame(unchanged, store.requireSnapshot())

        val cleared = store.journal.saveEntry(
            entry.id,
            JournalEntryEdit(mood = Change(null), link = Change(null), journal = Change(null)),
        ).saved()
        assertNull(cleared.mood)
        assertNull(cleared.link)
        assertTrue(store.requireSnapshot().journals.single { it.isMain }.id == cleared.journalId)
    }

    @Test
    public fun `deleting an entry hands it back, and bringing it back makes it newer`() = journalTest { store, _ ->
        val entry = store.journal.addEntry(NewJournalEntry(day = TODAY, body = "keep me")).saved()

        assertEquals(entry, store.journal.deleteEntry(entry.id).saved())
        assertNull(store.reads.journalEntry(entry.id))
        assertEquals(WriteResult.Gone, store.journal.deleteEntry(entry.id))
        assertEquals(WriteResult.Gone, store.journal.saveEntry(entry.id, JournalEntryEdit()))

        val back = store.journal.bringBack(entry).saved()
        assertTrue(back.updatedAt > entry.updatedAt + 1)
        assertEquals(entry, back.copy(updatedAt = entry.updatedAt))
        assertEquals(back, store.reads.journalEntry(entry.id))
    }

    /** Flutter: "moving entry to full day is refused; same-day journal move allowed". */
    @Test
    public fun `a day holds 128 entries, and moving within a full day is allowed`() = journalTest { store, _ ->
        val work = store.journal.addJournal("Work").saved()
        var last: JournalEntry? = null
        repeat(MAX_JOURNAL_ENTRIES_PER_DAY) {
            last = store.journal.addEntry(NewJournalEntry(day = TODAY, body = "Today $it")).saved()
        }
        assertEquals(
            LimitRefusal.JournalEntriesOnDay,
            store.journal.addEntry(NewJournalEntry(day = TODAY, body = "Over")).refusedWith(),
        )
        val other = store.journal.addEntry(NewJournalEntry(day = YESTERDAY, body = "Yesterday")).saved()
        assertEquals(
            LimitRefusal.JournalEntriesOnDay,
            store.journal.saveEntry(other.id, JournalEntryEdit(day = Change(TODAY))).refusedWith(),
        )
        val full = checkNotNull(last)
        val moved = store.journal.saveEntry(full.id, JournalEntryEdit(journal = Change(work.id))).saved()
        assertEquals(work.id, moved.journalId)
        assertEquals(MAX_JOURNAL_ENTRIES_PER_DAY, store.reads.journalEntryCount(TODAY))
    }

    @Test
    public fun `32 journals and 100 stored rows are the most`() = journalTest { store, _ ->
        repeat(MAX_JOURNALS - 1) { store.journal.addJournal("J$it").saved() }
        assertEquals(LimitRefusal.Journals, store.journal.addJournal("Over").refusedWith())

        var stored = MAX_JOURNALS
        store.journal.deleteJournal(store.requireSnapshot().journals.last().id).saved()
        while (stored < MAX_JOURNALS_STORED) {
            val journal = store.journal.addJournal("Extra $stored").saved()
            stored++
            store.journal.deleteJournal(journal.id).saved()
        }
        assertEquals(LimitRefusal.JournalsStored, store.journal.addJournal("Too many").refusedWith())
    }

    @Test
    public fun `a journal is renamed and recoloured, and one that is gone says so`() = journalTest { store, _ ->
        val work = store.journal.addJournal(" Work ").saved()
        assertEquals("Work", work.name)
        assertTrue(work.position > 0)

        val saved = store.journal.saveJournal(work.id, "Job", PaletteColor.RED).saved()
        assertEquals("Job" to PaletteColor.RED, saved.name to saved.color)
        assertEquals(saved, store.journal.saveJournal(work.id, " Job ", PaletteColor.RED).saved())
        assertTrue(store.journal.saveJournal(work.id, "", PaletteColor.RED).refusedWith() is TextProblem.Empty)
        assertEquals(
            WriteResult.Gone,
            store.journal.saveJournal(JournalId("no"), "x", PaletteColor.RED),
        )
    }

    /** Flutter: "main journal cannot be deleted; deleting secondary journal blanks its entries". */
    @Test
    public fun `deleting a journal blanks its entries and the main one stays`() = journalTest { store, _ ->
        val main = store.requireSnapshot().journals.single()
        val work = store.journal.addJournal("Work", PaletteColor.BLUE).saved()
        val secret = store.journal.addEntry(
            NewJournalEntry(day = TODAY, body = "Secret work note", journal = work.id),
        ).saved()

        assertFailsWith<IllegalStateException> { store.journal.deleteJournal(main.id) }
        store.journal.deleteJournal(work.id).saved()

        assertEquals(listOf(main.id), store.requireSnapshot().journals.map { it.id })
        val marker = checkNotNull(store.applyTurn { journalEntries.find(secret.id) }.okValue())
        assertTrue(marker.deleted)
        assertEquals("" to null, marker.body to marker.journalId)
        assertEquals(WriteResult.Gone, store.journal.bringBack(secret))
    }

    @Test
    public fun `a person keeps up to 100 questions of their own`() = journalTest { store, _ ->
        val first = store.journal.addPrompt("  What went well?  ").saved()
        assertEquals("What went well?", first.text)
        repeat(MAX_PROMPTS - 1) { store.journal.addPrompt("Question $it").saved() }
        assertEquals(LimitRefusal.Prompts, store.journal.addPrompt("Over").refusedWith())

        store.journal.deletePrompt(first.id).saved()
        assertEquals(MAX_PROMPTS - 1, store.requireSnapshot().prompts.size)
        assertEquals(WriteResult.Gone, store.journal.deletePrompt(first.id))
    }

    @Test
    public fun `the patched snapshot is the one a freshly opened store reads`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(TODAY)
        withStore(dispatcher, clock) { store, temp ->
            store.startGuest().saved()
            val habit = store.addTestHabit("Run")
            val work = store.journal.addJournal("Work").saved()
            val gone = store.journal.addJournal("Gone").saved()
            store.journal.addEntry(
                NewJournalEntry(day = TODAY, body = "a", journal = work.id, link = JournalLink.ToHabit(habit.id)),
            ).saved()
            store.journal.addPrompt("Why?").saved()
            store.journal.deleteJournal(gone.id).saved()
            assertSameJournalAsReopened(temp, dispatcher, clock, store)
        }
    }

    private suspend fun assertSameJournalAsReopened(
        temp: TempHabitsDb,
        dispatcher: CoroutineDispatcher,
        clock: MutableClock,
        patched: HabitStore,
    ) {
        assertSameAsReopened(temp, dispatcher, clock, patched)
        val db = HabitsDb(temp.file, dispatcher) { Long.MAX_VALUE }
        val fresh = openStore(db = db, writer = dispatcher, clock = clock)
        try {
            assertEquals(fresh.requireSnapshot().journals, patched.requireSnapshot().journals)
            assertEquals(fresh.requireSnapshot().prompts, patched.requireSnapshot().prompts)
            assertEquals(fresh.reads.journalRows(), patched.reads.journalRows())
        } finally {
            fresh.close()
            db.close()
        }
    }

    /** A guest's store on a real file, at noon of [TODAY]. */
    private fun journalTest(block: suspend TestScope.(HabitStore, MutableClock) -> Unit) = runTest {
        val clock = testClock(TODAY)
        withStore(StandardTestDispatcher(testScheduler), clock) { store, _ ->
            store.startGuest().saved()
            block(store, clock)
        }
    }
}
