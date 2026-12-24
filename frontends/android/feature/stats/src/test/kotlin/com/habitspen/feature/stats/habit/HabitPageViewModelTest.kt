package com.habitspen.feature.stats.habit

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the Habit page keeps and what it writes (H-01..H-05). */
class HabitPageViewModelTest {

    @Test
    fun `the cards come once the page has arrived`() = onHabitPage {
        assertEquals(expected = false, actual = shown.hasArrived)

        send(HabitPageEvent.PageArrived)

        assertTrue(shown.hasArrived)
    }

    @Test
    fun `a note is saved on the value the day has`() = onHabitPage {
        log(ago = 1)
        send(HabitPageEvent.PickDay(NOW.minusDays(1)))
        send(HabitPageEvent.EditNote)
        send(HabitPageEvent.TypeNote("  A good chapter "))

        send(HabitPageEvent.SaveNote)

        assertNull(shown.draft)
        assertEquals(expected = HabitMessage.NoteSaved, actual = shown.message)
        assertEquals(expected = "A good chapter", actual = shown.notes.single().text)
        assertEquals(expected = 100, actual = shown.notes.single().value)
    }

    @Test
    fun `an emptied note is removed`() = onHabitPage {
        log(ago = 1, note = "Old")
        send(HabitPageEvent.PickDay(NOW.minusDays(1)))
        send(HabitPageEvent.EditNote)
        send(HabitPageEvent.TypeNote(""))

        send(HabitPageEvent.SaveNote)

        assertEquals(expected = HabitMessage.NoteRemoved, actual = shown.message)
        assertTrue(shown.notes.isEmpty())
    }

    @Test
    fun `a day cleared while its note is typed saves nothing`() = onHabitPage {
        log(ago = 1)
        send(HabitPageEvent.PickDay(NOW.minusDays(1)))
        send(HabitPageEvent.EditNote)
        send(HabitPageEvent.TypeNote("Never"))
        store.clearEntry(habit = habit.id, day = NOW.minusDays(1))
        settle()

        send(HabitPageEvent.SaveNote)

        assertNull(shown.draft)
        assertNull(shown.message)
        assertTrue(shown.notes.isEmpty())
    }

    @Test
    fun `a day without a record has no note field`() = onHabitPage {
        send(HabitPageEvent.PickDay(NOW.minusDays(2)))
        send(HabitPageEvent.EditNote)

        assertNull(shown.draft)
    }

    @Test
    fun `a second tap and another month let go of the picked day`() = onHabitPage {
        send(HabitPageEvent.PickDay(NOW))
        send(HabitPageEvent.PickDay(NOW))
        assertNull(shown.calendar.picked)

        send(HabitPageEvent.PickDay(NOW))
        send(HabitPageEvent.ShowMonth(shown.calendar.first))

        assertNull(shown.calendar.picked)
    }

    @Test
    fun `a note opens its day in its month`() = onHabitPage {
        log(ago = 30, note = "October")

        send(HabitPageEvent.ShowDay(NOW.minusDays(30)))

        assertEquals(expected = 10, actual = shown.calendar.shown.monthValue)
        assertEquals(expected = NOW.minusDays(30), actual = shown.calendar.picked?.day)
    }

    @Test
    fun `an archived habit is restored and says so`() = onHabitPage {
        store.habits.archive(id = habit.id, today = NOW)
        settle()
        assertEquals(expected = NOW, actual = shown.header.archivedOn)

        send(HabitPageEvent.Restore)

        assertNull(shown.header.archivedOn)
        assertEquals(expected = HabitMessage.Restored("Read"), actual = shown.message)
    }

    @Test
    fun `a deleted habit leaves a page that says so`() = onHabitPage {
        store.habits.delete(habit.id)
        settle()

        assertEquals(expected = HabitPageUiState.Deleted, actual = model.state.value)
    }
}
