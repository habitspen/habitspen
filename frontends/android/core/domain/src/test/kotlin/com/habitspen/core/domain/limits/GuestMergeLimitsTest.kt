package com.habitspen.core.domain.limits

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Merging a file on a guest phone keeps every limit: each one exactly at it and one past it (C11). */
public class GuestMergeLimitsTest {

    private fun atAndPast(max: Int, refusal: LimitRefusal, counts: (Int) -> HeldCounts) {
        val held = counts(max - 1)
        assertNull(checkImport(held = held, adding = counts(1), busiestDay = 0), "$refusal at the limit")
        assertEquals(expected = refusal, actual = checkImport(held = held, adding = counts(2), busiestDay = 0))
    }

    @Test
    public fun `every limit of the whole phone`() {
        val active = LimitRefusal.ActiveHabits(LimitRefusal.Action.ADD)
        atAndPast(MAX_ACTIVE_HABITS, active) { HeldCounts(activeHabits = it) }
        atAndPast(MAX_HABITS, LimitRefusal.Habits) { HeldCounts(habits = it) }
        atAndPast(MAX_ROUTINES, LimitRefusal.Routines) { HeldCounts(routines = it) }
        atAndPast(MAX_JOURNALS, LimitRefusal.Journals) { HeldCounts(journals = it) }
        atAndPast(MAX_JOURNALS_STORED, LimitRefusal.JournalsStored) { HeldCounts(storedJournals = it) }
        atAndPast(MAX_JOURNAL_ENTRIES, LimitRefusal.JournalEntries) { HeldCounts(journalEntries = it) }
        atAndPast(MAX_PROMPTS, LimitRefusal.Prompts) { HeldCounts(prompts = it) }
        atAndPast(MAX_LOGGED_HABIT_DAYS, LimitRefusal.LoggedDays) { HeldCounts(loggedDays = it) }
    }

    @Test
    public fun `journal entries on one day`() {
        val nothing = HeldCounts()
        assertNull(checkImport(held = nothing, adding = nothing, busiestDay = MAX_JOURNAL_ENTRIES_PER_DAY))
        val past = MAX_JOURNAL_ENTRIES_PER_DAY + 1
        val refused = checkImport(held = nothing, adding = nothing, busiestDay = past)
        assertEquals(expected = LimitRefusal.JournalEntriesOnDay, actual = refused)
    }

    @Test
    public fun `a phone already past a limit still takes in other things`() {
        val held = HeldCounts(activeHabits = MAX_ACTIVE_HABITS + 10)
        assertNull(checkImport(held = held, adding = HeldCounts(journalEntries = 3), busiestDay = 1))
    }
}
