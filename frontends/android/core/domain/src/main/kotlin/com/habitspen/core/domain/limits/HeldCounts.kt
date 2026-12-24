package com.habitspen.core.domain.limits

/** How many of each limited thing there are: what a phone holds, or what a file would add. */
public data class HeldCounts(
    /** Habits that aren't archived. */
    val activeHabits: Int = 0,
    /** Habits, archived ones included. */
    val habits: Int = 0,
    /** Routines. */
    val routines: Int = 0,
    /** Journals, the main one included. */
    val journals: Int = 0,
    /** Journal rows, deletion markers included. */
    val storedJournals: Int = 0,
    /** Journal entries. */
    val journalEntries: Int = 0,
    /** Custom prompts. */
    val prompts: Int = 0,
    /** Logged habit-days, deletion markers included. */
    val loggedDays: Int = 0,
)

private class Ceiling(val count: (HeldCounts) -> Int, val max: Int, val refusal: LimitRefusal)

private val BEFORE_THE_DAY = listOf(
    Ceiling({ it.activeHabits }, MAX_ACTIVE_HABITS, LimitRefusal.ActiveHabits(LimitRefusal.Action.ADD)),
    Ceiling({ it.habits }, MAX_HABITS, LimitRefusal.Habits),
    Ceiling({ it.routines }, MAX_ROUTINES, LimitRefusal.Routines),
    Ceiling({ it.journals }, MAX_JOURNALS, LimitRefusal.Journals),
    Ceiling({ it.storedJournals }, MAX_JOURNALS_STORED, LimitRefusal.JournalsStored),
)

private val AFTER_THE_DAY = listOf(
    Ceiling({ it.journalEntries }, MAX_JOURNAL_ENTRIES, LimitRefusal.JournalEntries),
    Ceiling({ it.prompts }, MAX_PROMPTS, LimitRefusal.Prompts),
    Ceiling({ it.loggedDays }, MAX_LOGGED_HABIT_DAYS, LimitRefusal.LoggedDays),
)

/**
 * The first limit a file would take the phone past (03 §7.5, choice C11), or null. Only what the
 * file adds to counts: a phone already above a limit still takes in other things.
 * [busiestDay] is the most journal entries any day the file writes on would have.
 */
public fun checkImport(held: HeldCounts, adding: HeldCounts, busiestDay: Int): LimitRefusal? {
    fun first(ceilings: List<Ceiling>): LimitRefusal? = ceilings.firstOrNull {
        val added = it.count(adding)
        added > 0 && it.count(held) + added > it.max
    }?.refusal
    val day = if (busiestDay > MAX_JOURNAL_ENTRIES_PER_DAY) LimitRefusal.JournalEntriesOnDay else null
    return first(BEFORE_THE_DAY) ?: day ?: first(AFTER_THE_DAY)
}
