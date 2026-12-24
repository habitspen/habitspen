package com.habitspen.feature.journal.tab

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
import kotlin.test.assertTrue

/** The filter sheet and its chips (J-02, `journal_screen_test.dart`). */
class JournalFilterTest {

    @BeforeTest
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
    }

    private fun JournalViewModel.options(): FilterOptions = assertIs<JournalSheet.Filter>(state.value.sheet).options

    /** J-02. */
    @Test
    fun `the sheet offers active habits, then Routines, and the tags by alphabet`() = runTest {
        journaling(this) {
            habit("Run")
            val old = habit("Old")
            store.habits.archive(old, TODAY)
            entry("#zeta and #alpha")
            val model = model()

            send(model, JournalEvent.OpenFilter)

            assertEquals(expected = listOf("Run"), actual = model.options().links.map { it.name })
            assertEquals(expected = listOf("alpha", "zeta"), actual = model.options().tags)
        }
    }

    /** J-02. */
    @Test
    fun `each pick filters at once, one in each group, and a second tap takes it back`() = runTest {
        journaling(this) {
            val run = habit("Run")
            val link = JournalLink.ToHabit(run)
            entry(NewJournalEntry(day = TODAY, body = "Fast #track", mood = Mood.GREAT, link = link))
            entry(NewJournalEntry(day = TODAY, body = "Slow", mood = Mood.LOW))
            val model = model()
            send(model, JournalEvent.OpenFilter, JournalEvent.ToggleMood(Mood.LOW))
            assertEquals(expected = 1, actual = model.state.value.count)

            send(model, JournalEvent.ToggleMood(Mood.GREAT), JournalEvent.ToggleLink(link))
            assertEquals(expected = Mood.GREAT, actual = model.options().mood)
            assertEquals(expected = 1, actual = model.state.value.count)
            send(model, JournalEvent.ToggleTag("track"))
            assertEquals(
                expected = listOf(
                    ActiveFilter.OfMood(Mood.GREAT),
                    ActiveFilter.OfLink(link, "Run"),
                    ActiveFilter.OfTag("track"),
                ),
                actual = model.state.value.filters,
            )

            send(model, JournalEvent.ToggleMood(Mood.GREAT), JournalEvent.RemoveFilter(ActiveFilter.OfTag("track")))

            assertEquals(expected = listOf(ActiveFilter.OfLink(link, "Run")), actual = model.state.value.filters)
        }
    }

    /** J-02. */
    @Test
    fun `the sheet's Clear leaves the search, the one under the header takes it too`() = runTest {
        journaling(this) {
            entry(NewJournalEntry(day = TODAY, body = "Tea", mood = Mood.GOOD))
            val model = model()
            send(model, JournalEvent.Search("tea"), JournalEvent.ToggleMood(Mood.GOOD))

            send(model, JournalEvent.ClearSheetFilters)
            assertTrue(!model.state.value.isFiltered)
            assertEquals(expected = "tea", actual = model.state.value.search.text)

            send(model, JournalEvent.ToggleMood(Mood.GOOD), JournalEvent.ClearAll)

            assertTrue(!model.state.value.narrows)
            assertNull(model.state.value.emptiness)
        }
    }
}
