package com.habitspen.feature.journal.tab

import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.PaletteColor
import java.time.LocalDate

/** What can happen on the Journal tab and its sheets. */
internal sealed interface JournalEvent {
    /** Something the editor of a journal holds or asks. */
    sealed interface InEditor : JournalEvent

    /** Something that changes what is stored. */
    sealed interface Writing : JournalEvent

    data class PickJournal(val journal: JournalId?) : Writing

    data object OpenJournals : JournalEvent

    data object OpenFilter : JournalEvent

    /** The editor of a journal, or of a new one with null. */
    data class OpenEditor(val journal: JournalId?) : JournalEvent

    data object CloseSheet : JournalEvent

    data object OpenSearch : JournalEvent

    /** The pill goes; the words stay and keep filtering. */
    data object CloseSearch : JournalEvent

    data class Search(val text: String) : JournalEvent

    /** Another tab is in view: an empty search closes, one with words stays. */
    data object LeftTab : JournalEvent

    /** A second tap takes a choice back. */
    data class ToggleMood(val mood: Mood) : JournalEvent

    data class ToggleLink(val link: JournalLink) : JournalEvent

    data class ToggleTag(val tag: String) : JournalEvent

    data class RemoveFilter(val filter: ActiveFilter) : JournalEvent

    /** The filter sheet's own Clear: the search stays. */
    data object ClearSheetFilters : JournalEvent

    /** **Clear** under the header and **Clear filters** on an empty list: the search too. */
    data object ClearAll : JournalEvent

    /** A tap on a row: the entry's sheet. */
    data class OpenEntry(val entry: JournalEntryId) : JournalEvent

    /** Another day picked for an entry; it is saved at once. */
    data class MoveEntry(val entry: JournalEntryId, val day: LocalDate) : Writing

    /** A tag tapped in an entry: its sheet closes and the tab shows that tag. */
    data class FilterByTag(val tag: String) : JournalEvent

    /** A Routine tapped in an entry, the same way. */
    data class FilterByLink(val link: JournalLink) : JournalEvent

    data class DeleteEntry(val entry: JournalEntryId) : Writing

    data class UndoDelete(val entry: JournalEntry) : Writing

    data class EditorName(val name: String) : InEditor

    data class EditorColor(val color: PaletteColor) : InEditor

    data object EditorSave : InEditor, Writing

    /** Cancel, Back, a swipe down or the scrim. */
    data object EditorClose : InEditor

    data object EditorAskDelete : InEditor

    data object EditorDelete : InEditor, Writing

    /** **Keep** or **Keep editing**. */
    data object EditorKeep : InEditor

    data object EditorDiscard : InEditor

    data class NoticeShown(val id: Int) : JournalEvent
}
