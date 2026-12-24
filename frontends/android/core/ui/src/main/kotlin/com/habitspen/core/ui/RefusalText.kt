package com.habitspen.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.habitspen.core.domain.groups.GroupNameProblem
import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.domain.limits.TextField
import com.habitspen.core.domain.limits.TextProblem
import com.habitspen.core.domain.limits.WriteProblem

/**
 * What the person reads when a write is refused (03 §7.2, stage-b.md §9.1). A screen keeps the
 * [problem] in its state and asks for the words here, so no ViewModel holds a text.
 */
@Composable
public fun refusalText(problem: WriteProblem): String = when (problem) {
    is WriteProblem.GroupName -> groupNameProblemText(problem.problem)
    is WriteProblem.DaysCantChange -> stringResource(R.string.ui_days_cant_change, problem.habitName)
    is LimitRefusal -> limitText(problem)
    is TextProblem -> textProblemText(problem)
}

/** Why a Group name is refused (G16). */
@Composable
public fun groupNameProblemText(problem: GroupNameProblem): String = when (problem) {
    GroupNameProblem.Missing -> stringResource(R.string.ui_group_name_missing)
    GroupNameProblem.TooLong -> stringResource(R.string.ui_group_name_too_long)
    GroupNameProblem.Reserved -> stringResource(R.string.ui_group_name_reserved)
    is GroupNameProblem.Taken -> stringResource(R.string.ui_group_name_taken, problem.existing.name)
}

// Reason: one exhaustive table from refusal to words; splitting it would hide a missing case.
@Suppress("CyclomaticComplexMethod")
@Composable
private fun limitText(refusal: LimitRefusal): String = stringResource(
    when (refusal) {
        is LimitRefusal.ActiveHabits -> when (refusal.action) {
            LimitRefusal.Action.ADD -> R.string.ui_limit_active_habits_add
            LimitRefusal.Action.RESTORE -> R.string.ui_limit_active_habits_restore
        }

        LimitRefusal.Habits -> R.string.ui_limit_habits

        LimitRefusal.Routines -> R.string.ui_limit_routines

        LimitRefusal.Groups -> R.string.ui_limit_groups

        LimitRefusal.GroupsStored -> R.string.ui_limit_groups_stored

        LimitRefusal.Journals -> R.string.ui_limit_journals

        LimitRefusal.JournalsStored -> R.string.ui_limit_journals_stored

        LimitRefusal.JournalEntriesOnDay -> R.string.ui_limit_entries_on_day

        LimitRefusal.JournalEntries -> R.string.ui_limit_entries

        LimitRefusal.Prompts -> R.string.ui_limit_prompts

        LimitRefusal.LoggedDays -> R.string.ui_limit_logged_days
    },
)

@Composable
private fun textProblemText(problem: TextProblem): String = when (problem) {
    is TextProblem.Empty -> stringResource(
        when (problem.field) {
            TextField.JOURNAL_NAME -> R.string.ui_journal_name_empty
            TextField.ENTRY_TITLE, TextField.ENTRY_BODY -> R.string.ui_entry_body_empty
            TextField.PROMPT -> R.string.ui_prompt_empty
        },
    )

    is TextProblem.TooLong -> when (problem.field) {
        TextField.JOURNAL_NAME -> pluralStringResource(
            id = R.plurals.ui_journal_name_too_long,
            count = problem.max,
            problem.max,
        )

        TextField.ENTRY_TITLE -> pluralStringResource(
            id = R.plurals.ui_entry_title_too_long,
            count = problem.max,
            problem.max,
        )

        TextField.ENTRY_BODY -> stringResource(R.string.ui_entry_body_too_long)

        TextField.PROMPT -> pluralStringResource(id = R.plurals.ui_prompt_too_long, count = problem.max, problem.max)
    }
}

/** What a write that the database could not make says (choice C23). */
@Composable
public fun saveFailedText(storageFull: Boolean): String =
    stringResource(if (storageFull) R.string.ui_save_failed_full else R.string.ui_save_failed)
