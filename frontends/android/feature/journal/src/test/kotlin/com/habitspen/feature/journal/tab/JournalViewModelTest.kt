package com.habitspen.feature.journal.tab

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.data.NewJournalEntry
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.feature.journal.TODAY
import com.habitspen.feature.journal.journaling
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The Journal tab's state (J-01 to J-03). */
class JournalViewModelTest {

    @BeforeTest
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
    }

    private fun JournalUiState.titlesOrText(): List<String> =
        days.flatMap { day -> day.entries.map { it.title.ifEmpty { it.preview } } }

    /** J-03. */
    @Test
    fun `entries come day by day, newest first, with what each day reached`() = runTest {
        journaling(this) {
            val run = habit("Run")
            store.logEntry(run, TODAY, 100)
            entry("Older", day = TODAY.minusDays(1))
            entry("Morning", title = "First")
            entry(NewJournalEntry(day = TODAY, body = "Evening", mood = Mood.GOOD, link = JournalLink.ToHabit(run)))
            val state = model().state.value

            assertEquals(expected = 3, actual = state.count)
            assertEquals(expected = listOf("Today, 23 Dec", "Yesterday, 22 Dec"), actual = state.days.map { it.label })
            assertEquals(expected = listOf("Evening", "First", "Older"), actual = state.titlesOrText())
            assertEquals(expected = DayDone(percent = 100, complete = 1, due = 1), actual = state.days.first().done)
            assertNull(state.days.last().done)
            val evening = state.days.first().entries.first()
            assertEquals(expected = "Run", actual = evening.habit)
            assertEquals(expected = Mood.GOOD, actual = evening.mood)
            assertEquals(expected = "9:02", actual = evening.time)
            assertNull(state.emptiness)
        }
    }

    /** J-01. */
    @Test
    fun `an empty journal says so, and filters that leave nothing say No matches`() = runTest {
        journaling(this) {
            val model = model()
            assertEquals(expected = Emptiness.NO_ENTRIES, actual = model.state.value.emptiness)

            entry("Something")
            settle()
            assertNull(model.state.value.emptiness)
            send(model, JournalEvent.ToggleMood(Mood.LOW))

            assertEquals(expected = Emptiness.NO_MATCHES, actual = model.state.value.emptiness)
        }
    }

    /** J-02. */
    @Test
    fun `the search finds words and tags, and keeps them while another tab is in view`() = runTest {
        journaling(this) {
            entry("Deep work went well #focus")
            entry("Walked in the rain")
            val model = model()

            send(model, JournalEvent.OpenSearch, JournalEvent.Search("rain"))
            assertEquals(expected = listOf("Walked in the rain"), actual = model.state.value.titlesOrText())
            assertEquals(expected = 1, actual = model.state.value.count)

            send(model, JournalEvent.LeftTab)
            assertTrue(model.state.value.search.open)

            send(model, JournalEvent.Search("#focus"))
            assertEquals(expected = 1, actual = model.state.value.count)

            send(model, JournalEvent.Search(""), JournalEvent.LeftTab)
            assertEquals(expected = SearchState(), actual = model.state.value.search)
            assertEquals(expected = 2, actual = model.state.value.count)
        }
    }

    /** J-02: with thousands of entries each letter would build them all again. */
    @Test
    fun `a letter that finds the same entries builds nothing again`() = runTest {
        journaling(this) {
            entry("Rain all day")
            entry("Coffee")
            val model = model()
            val all = model.state.value.days.first().entries

            send(model, JournalEvent.OpenSearch, JournalEvent.Search("ra"))
            val found = model.state.value.days
            assertSame(expected = all.last(), actual = found.single().entries.single())
            send(model, JournalEvent.Search("rai"))

            assertSame(expected = found, actual = model.state.value.days)
        }
    }

    /** J-02: closing the pill keeps the words, and the filter circle stays apart from the search. */
    @Test
    fun `a closed search pill keeps filtering`() = runTest {
        journaling(this) {
            entry("Tea")
            entry("Coffee")
            val model = model()

            send(model, JournalEvent.OpenSearch, JournalEvent.Search("tea"), JournalEvent.CloseSearch)

            val state = model.state.value
            assertEquals(expected = 1, actual = state.count)
            assertTrue(state.isSearching)
            assertTrue(!state.isFiltered)
        }
    }

    /** J-03. */
    @Test
    fun `deleting an entry offers Undo, which brings it back`() = runTest {
        journaling(this) {
            val id = entry("Keep me")
            val model = model()

            send(model, JournalEvent.DeleteEntry(id))
            val noticed = checkNotNull(model.state.value.notice)
            val deleted = assertIs<JournalNotice.EntryDeleted>(noticed.notice)
            assertEquals(expected = 0, actual = model.state.value.count)

            send(model, JournalEvent.NoticeShown(noticed.id), JournalEvent.UndoDelete(deleted.entry))

            assertEquals(expected = listOf("Keep me"), actual = model.state.value.titlesOrText())
            assertNull(model.state.value.notice)
        }
    }

    /** J-01. */
    @Test
    fun `the journal picked is remembered, and gives the title and the list`() = runTest {
        journaling(this) {
            val work = journal("Work")
            entry(NewJournalEntry(day = TODAY, body = "At the desk", journal = work))
            entry("At home")
            val model = model()
            assertNull(model.state.value.journalName)
            assertEquals(
                expected = listOf(null, "Work"),
                actual = model.state.value.days.single().entries.map { it.journalName },
            )

            send(model, JournalEvent.OpenJournals, JournalEvent.PickJournal(work))

            val state = model.state.value
            assertEquals(expected = "Work", actual = state.journalName)
            assertEquals(expected = listOf("At the desk"), actual = state.titlesOrText())
            assertNull(state.days.single().entries.single().journalName)
            assertNull(state.sheet)
            assertEquals(expected = work, actual = snapshot().meta.lastJournalId)
            assertEquals(expected = "Work", actual = model().state.value.journalName)
        }
    }

    /** J-01. */
    @Test
    fun `a picked journal that is gone leaves All journals`() = runTest {
        journaling(this) {
            val work = journal("Work")
            entry("At home")
            val model = model()
            send(model, JournalEvent.PickJournal(work))
            assertEquals(expected = 0, actual = model.state.value.count)

            store.journal.deleteJournal(work)
            settle()

            assertNull(model.state.value.journalName)
            assertEquals(expected = 1, actual = model.state.value.count)
        }
    }

    /** Spec §3.1: what was searched, filtered and opened survives Android closing the app. */
    @Test
    fun `search, filters and the open sheet come back when the screen is made again`() = runTest {
        journaling(this) {
            entry(NewJournalEntry(day = TODAY, body = "Fine #walk", mood = Mood.OKAY))
            val saved = SavedStateHandle()
            val first = model(saved)
            send(
                first,
                JournalEvent.OpenSearch,
                JournalEvent.Search("fine"),
                JournalEvent.ToggleMood(Mood.OKAY),
                JournalEvent.ToggleTag("walk"),
                JournalEvent.OpenEditor(null),
                JournalEvent.EditorName("Trips"),
            )

            val again = model(saved).state.value

            assertEquals(expected = SearchState(open = true, text = "fine"), actual = again.search)
            assertEquals(expected = 2, actual = again.filters.size)
            assertEquals(expected = 1, actual = again.count)
            assertEquals(expected = "Trips", actual = assertIs<JournalSheet.Editor>(again.sheet).editor.name)
        }
    }
}
