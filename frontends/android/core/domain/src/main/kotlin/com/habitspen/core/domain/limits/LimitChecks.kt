package com.habitspen.core.domain.limits

import com.habitspen.core.domain.groups.GroupNameProblem
import com.habitspen.core.domain.groups.groupNameProblem
import com.habitspen.core.model.Group
import com.habitspen.core.model.codePointLength
import com.habitspen.core.model.trimWhiteSpace

/**
 * Any validation or quota problem that refuses a write before touching storage (03 §7.2).
 */
public sealed interface WriteProblem {
    /** A Group name failed the rules of [groupNameProblem] (G16, 03b §4). */
    public data class GroupName(
        /** Specific Group name rule that failed. */
        val problem: GroupNameProblem,
    ) : WriteProblem

    /**
     * A change of weekdays would have to change the past to fit the server's limit of 60 schedule
     * parts, so nothing is saved (owner decision K7, 03b §2.3).
     */
    public data class DaysCantChange(
        /** Name of the habit whose days stay as they are. */
        val habitName: String,
    ) : WriteProblem
}

/**
 * Quota refusals when adding or restoring an item exceeds the app's limits (SH-20, 03 §7.2).
 *
 * Refusal texts live in `:core:ui` string resources (`ui_limit_*`), never here.
 */
public sealed interface LimitRefusal : WriteProblem {
    /** Whether an active-habit limit refusal happened on add or restore. */
    public enum class Action {
        /** Refused while adding a new habit. */
        ADD,

        /** Refused while restoring or un-archiving an archived habit. */
        RESTORE,
    }

    /** Already at [MAX_ACTIVE_HABITS] active (non-archived) habits. */
    public data class ActiveHabits(
        /** Whether the caller tried to add or restore a habit. */
        val action: Action,
    ) : LimitRefusal

    /** Already at [MAX_HABITS] total live habits (archived included). */
    public data object Habits : LimitRefusal

    /** Already at [MAX_ROUTINES] live routines. */
    public data object Routines : LimitRefusal

    /** Already at [MAX_GROUPS] live Groups. */
    public data object Groups : LimitRefusal

    /** Already at [MAX_GROUPS_STORED] stored Group rows (deletion markers included). */
    public data object GroupsStored : LimitRefusal

    /** Already at [MAX_JOURNALS] live journals. */
    public data object Journals : LimitRefusal

    /** Already at [MAX_JOURNALS_STORED] stored journal rows (deletion markers included). */
    public data object JournalsStored : LimitRefusal

    /** Already at [MAX_JOURNAL_ENTRIES_PER_DAY] live journal entries on that calendar day. */
    public data object JournalEntriesOnDay : LimitRefusal

    /** Already at [MAX_JOURNAL_ENTRIES] live journal entries in total. */
    public data object JournalEntries : LimitRefusal

    /** A file would take the logged habit-days past [MAX_LOGGED_HABIT_DAYS]. */
    public data object LoggedDays : LimitRefusal

    /** Already at [MAX_PROMPTS] live custom journal prompts. */
    public data object Prompts : LimitRefusal
}

/**
 * Text fields validated by [TextProblem] (03 §7.2).
 */
public enum class TextField {
    /** Journal name (1..[MAX_JOURNAL_NAME] code points). */
    JOURNAL_NAME,

    /** Journal entry title (0..[MAX_ENTRY_TITLE] code points). */
    ENTRY_TITLE,

    /** Journal entry body (1..[MAX_ENTRY_BODY] code points). */
    ENTRY_BODY,

    /** Custom journal prompt text (1..[MAX_PROMPT_TEXT] code points). */
    PROMPT,
}

/**
 * Text-length or emptiness refusal returned before storage writes (03 §7.2).
 */
public sealed interface TextProblem : WriteProblem {
    /** The trimmed text of [field] is empty. */
    public data class Empty(
        /** Field that cannot be empty. */
        val field: TextField,
    ) : TextProblem

    /** The trimmed text of [field] exceeds [max] Unicode code points. */
    public data class TooLong(
        /** Field whose text was too long. */
        val field: TextField,
        /** Maximum allowed Unicode code points. */
        val max: Int,
    ) : TextProblem
}

/**
 * Checks limits for adding a new habit in Flutter's exact order: [LimitRefusal.ActiveHabits]
 * (`ADD`) before [LimitRefusal.Habits] (03 §7.2).
 */
public fun checkNewHabit(activeHabits: Int, liveHabits: Int): LimitRefusal? = when {
    activeHabits >= MAX_ACTIVE_HABITS -> LimitRefusal.ActiveHabits(LimitRefusal.Action.ADD)
    liveHabits >= MAX_HABITS -> LimitRefusal.Habits
    else -> null
}

/**
 * Checks the active-habit limit for restoring (or saving un-archived) an archived habit (03 §7.2).
 */
public fun checkRestoreHabit(activeHabits: Int): LimitRefusal? = if (activeHabits >= MAX_ACTIVE_HABITS) {
    LimitRefusal.ActiveHabits(LimitRefusal.Action.RESTORE)
} else {
    null
}

/**
 * Checks the limit for adding a new routine (03 §7.2).
 */
public fun checkNewRoutine(liveRoutines: Int): LimitRefusal? =
    if (liveRoutines >= MAX_ROUTINES) LimitRefusal.Routines else null

/**
 * Checks adding a new Group in Flutter's exact order: Group name ([groupNameProblem]), then
 * [LimitRefusal.Groups] against live Groups, then [LimitRefusal.GroupsStored] against all stored
 * rows including deletion markers (03 §7.2).
 */
public fun checkNewGroup(name: String, liveGroups: List<Group>, storedGroupRows: Int): WriteProblem? {
    val nameProblem = groupNameProblem(name = name, groups = liveGroups)
    return when {
        nameProblem != null -> WriteProblem.GroupName(nameProblem)
        liveGroups.size >= MAX_GROUPS -> LimitRefusal.Groups
        storedGroupRows >= MAX_GROUPS_STORED -> LimitRefusal.GroupsStored
        else -> null
    }
}

/**
 * Checks renaming a journal: trimmed [name] must be non-empty and at most [MAX_JOURNAL_NAME] code
 * points (03 §7.2).
 */
public fun checkRenameJournal(name: String): TextProblem? {
    val trimmed = name.trimWhiteSpace()
    return when {
        trimmed.isEmpty() -> TextProblem.Empty(TextField.JOURNAL_NAME)

        trimmed.codePointLength() > MAX_JOURNAL_NAME ->
            TextProblem.TooLong(TextField.JOURNAL_NAME, MAX_JOURNAL_NAME)

        else -> null
    }
}

/**
 * Checks adding a new journal in Flutter's exact order: name checks, then [LimitRefusal.Journals],
 * then [LimitRefusal.JournalsStored] (03 §7.2).
 */
public fun checkNewJournal(name: String, liveJournals: Int, storedJournalRows: Int): WriteProblem? =
    checkRenameJournal(name) ?: when {
        liveJournals >= MAX_JOURNALS -> LimitRefusal.Journals
        storedJournalRows >= MAX_JOURNALS_STORED -> LimitRefusal.JournalsStored
        else -> null
    }

/**
 * Checks adding a new journal entry in Flutter's exact order: title max length, body non-empty,
 * body max length, [LimitRefusal.JournalEntriesOnDay], then [LimitRefusal.JournalEntries] (03 §7.2).
 */
public fun checkNewJournalEntry(title: String, body: String, entriesOnDay: Int, totalEntries: Int): WriteProblem? =
    checkJournalEntryText(title = title, body = body) ?: when {
        entriesOnDay >= MAX_JOURNAL_ENTRIES_PER_DAY -> LimitRefusal.JournalEntriesOnDay
        totalEntries >= MAX_JOURNAL_ENTRIES -> LimitRefusal.JournalEntries
        else -> null
    }

/**
 * Checks editing an existing journal entry in Flutter's exact order: title and body checks, then
 * [LimitRefusal.JournalEntriesOnDay] only when [dayChanged] is true (03 §7.2).
 */
public fun checkEditJournalEntry(
    title: String,
    body: String,
    dayChanged: Boolean,
    entriesOnNewDay: Int,
): WriteProblem? = checkJournalEntryText(title = title, body = body) ?: if (
    dayChanged && entriesOnNewDay >= MAX_JOURNAL_ENTRIES_PER_DAY
) {
    LimitRefusal.JournalEntriesOnDay
} else {
    null
}

/**
 * Checks editing a custom prompt: trimmed [text] must be non-empty and at most [MAX_PROMPT_TEXT]
 * code points (03 §7.2).
 */
public fun checkEditPrompt(text: String): TextProblem? {
    val trimmed = text.trimWhiteSpace()
    return when {
        trimmed.isEmpty() -> TextProblem.Empty(TextField.PROMPT)

        trimmed.codePointLength() > MAX_PROMPT_TEXT ->
            TextProblem.TooLong(TextField.PROMPT, MAX_PROMPT_TEXT)

        else -> null
    }
}

/**
 * Checks adding a new custom prompt in Flutter's exact order: text checks, then
 * [LimitRefusal.Prompts] (03 §7.2).
 */
public fun checkNewPrompt(text: String, livePrompts: Int): WriteProblem? =
    checkEditPrompt(text) ?: if (livePrompts >= MAX_PROMPTS) LimitRefusal.Prompts else null

/**
 * Computes the next position for a newly created habit, routine, Group, journal, or prompt:
 * `0` when [existing] is empty, else `min(existing.max() + 1, MAX_POSITION)` (03 §2.1).
 */
public fun nextPosition(existing: Iterable<Int>): Int {
    val highest = existing.maxOrNull() ?: return 0
    return if (highest >= MAX_POSITION) MAX_POSITION else highest + 1
}

/**
 * Computes a monotonically increasing change stamp strictly greater than [previous] (03 §2.1,
 * Flutter `_stamp`).
 */
public fun nextStamp(nowMs: Long, previous: Long?): Long {
    val minNext = (previous ?: 0L) + 1L
    return if (nowMs > minNext) nowMs else minNext
}

private fun checkJournalEntryText(title: String, body: String): TextProblem? {
    val trimmedTitle = title.trimWhiteSpace()
    if (trimmedTitle.codePointLength() > MAX_ENTRY_TITLE) {
        return TextProblem.TooLong(TextField.ENTRY_TITLE, MAX_ENTRY_TITLE)
    }
    val trimmedBody = body.trimWhiteSpace()
    return when {
        trimmedBody.isEmpty() -> TextProblem.Empty(TextField.ENTRY_BODY)

        trimmedBody.codePointLength() > MAX_ENTRY_BODY ->
            TextProblem.TooLong(TextField.ENTRY_BODY, MAX_ENTRY_BODY)

        else -> null
    }
}
