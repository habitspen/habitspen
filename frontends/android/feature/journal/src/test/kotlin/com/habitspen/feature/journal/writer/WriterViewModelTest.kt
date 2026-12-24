package com.habitspen.feature.journal.writer

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.data.NewJournalEntry
import com.habitspen.core.domain.limits.MAX_ENTRY_BODY
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.feature.journal.Journaling
import com.habitspen.feature.journal.TODAY
import com.habitspen.feature.journal.journaling
import com.habitspen.feature.journal.navigation.JournalWriterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The writer (J-05, J-06, `composer_sheet.dart`). */
class WriterViewModelTest {

    @BeforeTest
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
    }

    private suspend fun Journaling.stored(id: JournalEntryId): JournalEntry =
        assertNotNull(store.reads.journalEntry(id))

    private suspend fun Journaling.all(): List<String> = store.reads.journalRows().map { stored(it.id).body }

    /** J-05. */
    @Test
    fun `a new entry is for today in the main journal and has nothing to lose`() = runTest {
        journaling(this) {
            val model = writer()

            assertTrue(model.shown.isReady)
            assertTrue(model.shown.isNew)
            assertEquals(expected = TODAY, actual = model.shown.day)
            assertEquals(expected = "Today, 23 Dec", actual = model.shown.dayLabel)
            assertTrue(snapshot().journals.first { it.isMain }.id == model.shown.journal?.id)
            assertFalse(model.shown.isDirty)

            send(model, WriterEvent.Cancel)

            assertTrue(model.shown.isDone)
        }
    }

    /** J-05. */
    @Test
    fun `an entry is added with what was picked, trimmed, and says so`() = runTest {
        journaling(this) {
            val work = journal("Work")
            val habit = habit("Read")
            val model = writer(JournalWriterKey(day = "2026-12-20", journalId = work.value))

            send(
                model,
                WriterEvent.Title("  A day "),
                WriterEvent.Body("  Went **well** #calm  "),
                WriterEvent.PickMood(Mood.GREAT),
                WriterEvent.PickLink(JournalLink.ToHabit(habit)),
                WriterEvent.Save,
            )

            assertEquals(expected = WriterNotice.Saved, actual = model.said())
            assertTrue(model.shown.isDone)
            val entry = stored(store.reads.journalRows().single().id)
            assertEquals(expected = "A day", actual = entry.title)
            assertEquals(expected = "Went **well** #calm", actual = entry.body)
            assertEquals(expected = work, actual = entry.journalId)
            assertEquals(expected = Mood.GREAT, actual = entry.mood)
            assertEquals(expected = listOf("calm"), actual = entry.tags)
            assertEquals(expected = JournalLink.ToHabit(habit), actual = entry.link)
            assertEquals(expected = "2026-12-20", actual = entry.day.toString())
        }
    }

    /** J-05. */
    @Test
    fun `nothing is saved without words, or with too many`() = runTest {
        journaling(this) {
            val model = writer()

            send(model, WriterEvent.Body("   "), WriterEvent.Save)
            assertEquals(expected = WriterNotice.EmptyBody, actual = model.said())

            send(model, WriterEvent.Body("a".repeat(MAX_ENTRY_BODY + 1)), WriterEvent.Save)
            assertEquals(expected = WriterNotice.TooLong(MAX_ENTRY_BODY + 1), actual = model.said())
            assertFalse(model.shown.isDone)
            assertEquals(expected = emptyList(), actual = all())
        }
    }

    /** J-05. */
    @Test
    fun `an edited entry opens unchanged and saves what was changed`() = runTest {
        journaling(this) {
            val id = entry(NewJournalEntry(day = TODAY, body = "__as__ it *was*", tags = listOf("extra")))
            val model = writer(JournalWriterKey(entryId = id.value))

            assertFalse(model.shown.isNew)
            assertEquals(expected = "09:00", actual = model.shown.time)
            assertEquals(expected = listOf("extra"), actual = model.shown.tags)
            assertFalse(model.shown.isDirty)

            send(model, WriterEvent.Title("Named"), WriterEvent.RemoveTag("extra"), WriterEvent.Save)

            assertEquals(expected = WriterNotice.Updated, actual = model.said())
            val entry = stored(id)
            assertEquals(expected = "Named", actual = entry.title)
            assertEquals(expected = "__as__ it *was*", actual = entry.body)
            assertEquals(expected = emptyList(), actual = entry.tags)
        }
    }

    /** J-05. */
    @Test
    fun `an entry deleted before it opens closes the writer`() = runTest {
        journaling(this) {
            val model = writer(JournalWriterKey(entryId = "gone"))

            assertTrue(model.shown.isDone)
            assertFalse(model.shown.isReady)
        }
    }

    /** J-05. */
    @Test
    fun `back closes the card, then a panel, and asks before losing words`() = runTest {
        journaling(this) {
            val model = writer()
            send(model, WriterEvent.Body("kept"), WriterEvent.Toggle(WriterPanel.MOOD), WriterEvent.Back)
            assertEquals(expected = WriterPanel.NONE, actual = model.shown.panel)
            assertFalse(model.shown.asksToDiscard)

            send(model, WriterEvent.Back)
            assertTrue(model.shown.asksToDiscard)
            send(model, WriterEvent.Back)
            assertFalse(model.shown.asksToDiscard)

            send(model, WriterEvent.Cancel, WriterEvent.KeepEditing)
            assertFalse(model.shown.isDone)
            send(model, WriterEvent.Cancel, WriterEvent.Discard)
            assertTrue(model.shown.isDone)
            assertEquals(expected = emptyList(), actual = all())
        }
    }

    /** J-05. */
    @Test
    fun `picking closes the panel, and picking a prompt again takes it away`() = runTest {
        journaling(this) {
            val model = writer()

            send(model, WriterEvent.Toggle(WriterPanel.PROMPT), WriterEvent.PickPrompt("Why?"))
            assertEquals(expected = "Why?", actual = model.shown.prompt)
            assertEquals(expected = WriterPanel.NONE, actual = model.shown.panel)
            assertTrue(model.shown.isDirty)

            send(model, WriterEvent.PickPrompt("Why?"))
            assertEquals(expected = "", actual = model.shown.prompt)
            assertFalse(model.shown.isDirty)
        }
    }

    /** J-05, NFR-03. */
    @Test
    fun `what was typed comes back after Android closed the app`() = runTest {
        journaling(this) {
            val id = entry("first words")
            val saved = SavedStateHandle()
            val key = JournalWriterKey(entryId = id.value)
            send(writer(key, saved), WriterEvent.Body("more words"), WriterEvent.PickMood(Mood.OKAY))

            val again = writer(key, saved)

            assertEquals(expected = "more words", actual = again.shown.body)
            assertEquals(expected = Mood.OKAY, actual = again.shown.mood)
            assertTrue(again.shown.isDirty)
        }
    }
}
