package com.habitspen.core.domain.limits

import com.habitspen.core.domain.groups.GroupNameProblem
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import kotlin.test.Test

/**
 * Verifies every limit and text check in Flutter's exact order, plus `nextPosition` and
 * `nextStamp` (SH-20, 03 §2.1, §7.2, §8).
 */
public class LimitChecksTest {

    @Test
    public fun `new habit and restore habit check active limit before total limit`() {
        assertNull(checkNewHabit(activeHabits = 511, liveHabits = 1_023))
        assertEquals(
            LimitRefusal.ActiveHabits(LimitRefusal.Action.ADD),
            checkNewHabit(activeHabits = 512, liveHabits = 512),
        )
        // Active limit wins over total limit when both are reached.
        assertEquals(
            LimitRefusal.ActiveHabits(LimitRefusal.Action.ADD),
            checkNewHabit(activeHabits = 512, liveHabits = 1_024),
        )
        assertEquals(
            LimitRefusal.Habits,
            checkNewHabit(activeHabits = 511, liveHabits = 1_024),
        )

        assertNull(checkRestoreHabit(activeHabits = 511))
        assertEquals(
            LimitRefusal.ActiveHabits(LimitRefusal.Action.RESTORE),
            checkRestoreHabit(activeHabits = 512),
        )
    }

    @Test
    public fun `new routine checks live routines at 127 and 128`() {
        assertNull(checkNewRoutine(liveRoutines = 127))
        assertEquals(LimitRefusal.Routines, checkNewRoutine(liveRoutines = 128))
    }

    @Test
    public fun `new Group checks name, then live count, then stored row count`() {
        val groups127 = List(127) { i -> Group(id = GroupId("g$i"), name = "Group $i") }
        val groups128 = groups127 + Group(id = GroupId("g127"), name = "Group 127")

        // Name problem wins even when both live and stored counts are full.
        assertEquals(
            WriteProblem.GroupName(GroupNameProblem.Missing),
            checkNewGroup(name = "  ", liveGroups = groups128, storedGroupRows = 384),
        )
        assertEquals(
            WriteProblem.GroupName(GroupNameProblem.Reserved),
            checkNewGroup(name = "completed", liveGroups = groups128, storedGroupRows = 384),
        )

        assertNull(checkNewGroup(name = "Fresh", liveGroups = groups127, storedGroupRows = 383))
        assertEquals(
            LimitRefusal.Groups,
            checkNewGroup(name = "Fresh", liveGroups = groups128, storedGroupRows = 383),
        )
        assertEquals(
            LimitRefusal.Groups,
            checkNewGroup(name = "Fresh", liveGroups = groups128, storedGroupRows = 384),
        )
        assertEquals(
            LimitRefusal.GroupsStored,
            checkNewGroup(name = "Fresh", liveGroups = groups127, storedGroupRows = 384),
        )
    }

    @Test
    public fun `new and renamed journals check name, then live count, then stored row count`() {
        assertEquals(
            TextProblem.Empty(TextField.JOURNAL_NAME),
            checkRenameJournal(" \u00A0\uFEFF "),
        )
        assertNull(checkRenameJournal("🏃".repeat(40)))
        assertEquals(
            TextProblem.TooLong(TextField.JOURNAL_NAME, MAX_JOURNAL_NAME),
            checkRenameJournal("🏃".repeat(41)),
        )

        // Name problems win over journal quotas.
        assertEquals(
            TextProblem.Empty(TextField.JOURNAL_NAME),
            checkNewJournal(name = "", liveJournals = 32, storedJournalRows = 100),
        )
        assertEquals(
            TextProblem.TooLong(TextField.JOURNAL_NAME, MAX_JOURNAL_NAME),
            checkNewJournal(name = "a".repeat(41), liveJournals = 32, storedJournalRows = 100),
        )

        assertNull(checkNewJournal(name = "Work", liveJournals = 31, storedJournalRows = 99))
        assertEquals(
            LimitRefusal.Journals,
            checkNewJournal(name = "Work", liveJournals = 32, storedJournalRows = 99),
        )
        assertEquals(
            LimitRefusal.Journals,
            checkNewJournal(name = "Work", liveJournals = 32, storedJournalRows = 100),
        )
        assertEquals(
            LimitRefusal.JournalsStored,
            checkNewJournal(name = "Work", liveJournals = 31, storedJournalRows = 100),
        )
    }

    @Test
    public fun `new and edited journal entries check title, body, per-day cap, then total cap`() {
        val maxTitle = "t".repeat(120)
        val tooLongTitle = "t".repeat(121)
        val maxBody = "b".repeat(50_000)
        val tooLongBody = "b".repeat(50_001)

        // Title too long wins over empty body and counts.
        assertEquals(
            TextProblem.TooLong(TextField.ENTRY_TITLE, MAX_ENTRY_TITLE),
            checkNewJournalEntry(title = tooLongTitle, body = "", entriesOnDay = 128, totalEntries = 50_000),
        )
        // Body empty wins over counts.
        assertEquals(
            TextProblem.Empty(TextField.ENTRY_BODY),
            checkNewJournalEntry(title = "", body = "  ", entriesOnDay = 128, totalEntries = 50_000),
        )
        // Body too long wins over counts.
        assertEquals(
            TextProblem.TooLong(TextField.ENTRY_BODY, MAX_ENTRY_BODY),
            checkNewJournalEntry(title = maxTitle, body = tooLongBody, entriesOnDay = 128, totalEntries = 50_000),
        )
        // Empty title + max body within limits passes.
        assertNull(checkNewJournalEntry(title = "", body = maxBody, entriesOnDay = 127, totalEntries = 49_999))
        // Per-day limit checked before total limit.
        assertEquals(
            LimitRefusal.JournalEntriesOnDay,
            checkNewJournalEntry(title = maxTitle, body = "ok", entriesOnDay = 128, totalEntries = 50_000),
        )
        assertEquals(
            LimitRefusal.JournalEntries,
            checkNewJournalEntry(title = maxTitle, body = "ok", entriesOnDay = 127, totalEntries = 50_000),
        )

        // Edit entry: same text order; per-day cap checked ONLY when dayChanged is true.
        assertEquals(
            TextProblem.TooLong(TextField.ENTRY_TITLE, MAX_ENTRY_TITLE),
            checkEditJournalEntry(title = tooLongTitle, body = "", dayChanged = true, entriesOnNewDay = 128),
        )
        assertNull(checkEditJournalEntry(title = "", body = "ok", dayChanged = false, entriesOnNewDay = 128))
        assertNull(checkEditJournalEntry(title = "", body = "ok", dayChanged = true, entriesOnNewDay = 127))
        assertEquals(
            LimitRefusal.JournalEntriesOnDay,
            checkEditJournalEntry(title = "", body = "ok", dayChanged = true, entriesOnNewDay = 128),
        )
    }

    @Test
    public fun `new and edited custom prompts check text before prompt count`() {
        assertEquals(TextProblem.Empty(TextField.PROMPT), checkEditPrompt("  "))
        assertNull(checkEditPrompt("p".repeat(300)))
        assertEquals(
            TextProblem.TooLong(TextField.PROMPT, MAX_PROMPT_TEXT),
            checkEditPrompt("p".repeat(301)),
        )

        assertEquals(TextProblem.Empty(TextField.PROMPT), checkNewPrompt(text = "", livePrompts = 100))
        assertEquals(
            TextProblem.TooLong(TextField.PROMPT, MAX_PROMPT_TEXT),
            checkNewPrompt(text = "p".repeat(301), livePrompts = 100),
        )
        assertNull(checkNewPrompt(text = "What mattered today?", livePrompts = 99))
        assertEquals(LimitRefusal.Prompts, checkNewPrompt(text = "What mattered today?", livePrompts = 100))
    }

    @Test
    public fun `nextPosition starts at 0 and caps at MAX_POSITION`() {
        assertEquals(0, nextPosition(emptyList()))
        assertEquals(1, nextPosition(listOf(0)))
        assertEquals(6, nextPosition(listOf(0, 5, 2)))
        assertEquals(MAX_POSITION, nextPosition(listOf(MAX_POSITION - 1)))
        assertEquals(MAX_POSITION, nextPosition(listOf(MAX_POSITION)))
        assertEquals(MAX_POSITION, nextPosition(listOf(Int.MAX_VALUE)))
    }

    @Test
    public fun `nextStamp is strictly newer than previous`() {
        assertEquals(1_700_000_000_000L, nextStamp(nowMs = 1_700_000_000_000L, previous = null))
        assertEquals(1L, nextStamp(nowMs = 0L, previous = null))
        assertEquals(200L, nextStamp(nowMs = 200L, previous = 100L))
        assertEquals(101L, nextStamp(nowMs = 100L, previous = 100L))
        assertEquals(101L, nextStamp(nowMs = 50L, previous = 100L))
    }
}
