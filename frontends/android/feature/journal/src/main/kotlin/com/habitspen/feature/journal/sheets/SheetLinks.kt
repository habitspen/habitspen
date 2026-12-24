package com.habitspen.feature.journal.sheets

import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntryId

/** Where a sheet of the tab leads that the tab itself can't go. */
internal data class SheetLinks(
    /** Opens the writer above the entry's sheet. */
    val onEdit: (JournalEntryId) -> Unit,
    val onOpenHabit: (HabitId) -> Unit,
)
