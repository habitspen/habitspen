package com.habitspen.feature.journal.tab

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.PaletteColor
import java.time.LocalDate

/** An entry as a row of the list shows it. */
@Immutable
internal data class EntryCard(
    val id: JournalEntryId,
    /** "9:54". */
    val time: String,
    val mood: Mood?,
    /** Empty when it has none. */
    val title: String,
    val prompt: String,
    /** The start of its text, marks included. */
    val preview: String,
    val habit: String?,
    val routine: String?,
    /** The tags that aren't in the text. */
    val tags: List<String>,
    /** Said under All journals, for a journal that isn't the main one. */
    val journalName: String?,
    /** What wrote it, or empty. */
    val source: String,
)

/** "80% · 4 of 5 done". */
@Immutable
internal data class DayDone(val percent: Int, val complete: Int, val due: Int)

/** A day of the list with its entries, newest first. */
@Immutable
internal data class JournalDay(
    val day: LocalDate,
    val label: String,
    /** Null when nothing was due that day. */
    val done: DayDone?,
    val entries: List<EntryCard>,
)

/** Why the list has no entry. */
internal enum class Emptiness { NO_ENTRIES, NO_MATCHES }

/** The search pill: whether it is out, and what is typed in it. The words filter also while it is in. */
@Immutable
internal data class SearchState(val open: Boolean = false, val text: String = "")

/** One of the filter sheet's three filters, as the chip under the header shows it. */
@Immutable
internal sealed interface ActiveFilter {
    data class OfMood(val mood: Mood) : ActiveFilter

    /** [name] is null when what it names is gone. */
    data class OfLink(val link: JournalLink, val name: String?) : ActiveFilter

    data class OfTag(val tag: String) : ActiveFilter
}

/** A habit or a Routine to filter by. */
@Immutable
internal data class LinkChoice(val link: JournalLink, val name: String, val color: ColorKey)

/** What the filter sheet offers, and what is picked. */
@Immutable
internal data class FilterOptions(
    val mood: Mood? = null,
    val link: JournalLink? = null,
    val tag: String? = null,
    val links: List<LinkChoice> = emptyList(),
    /** Every tag of the entries of the journal in view, by alphabet. */
    val tags: List<String> = emptyList(),
) {
    val isSet: Boolean get() = mood != null || link != null || tag != null
}

/** A row of the Journals sheet. */
@Immutable
internal data class JournalChoice(
    /** Null for All journals. */
    val id: JournalId?,
    val name: String,
    val color: PaletteColor?,
    val count: Int,
    val selected: Boolean,
)

/** What a card over the journal editor asks. */
internal enum class EditorQuestion { DELETE, DISCARD }

/** The journal editor: a new journal when [id] is null. */
@Immutable
internal data class JournalEditorState(
    val id: JournalId?,
    val name: String,
    val color: PaletteColor,
    val isMain: Boolean = false,
    /** Entries the journal holds, for the question before it is deleted. */
    val entries: Int = 0,
    val canSave: Boolean = false,
    /** Changed and not saved: closing asks first. */
    val dirty: Boolean = false,
    val question: EditorQuestion? = null,
    val problem: WriteProblem? = null,
)

/** A habit or a Routine an entry is linked to. */
@Immutable
internal data class LinkedName(val link: JournalLink, val name: String, val color: ColorKey)

/** An entry as its sheet shows it (J-04). */
@Immutable
internal data class EntryView(
    val id: JournalEntryId,
    val day: LocalDate,
    val today: LocalDate,
    val title: String,
    /** "Today, 8 Dec". */
    val dayLabel: String,
    /** "09:54". */
    val time: String,
    val mood: Mood?,
    val journalName: String?,
    val journalColor: PaletteColor?,
    val prompt: String,
    /** The whole text, marks included. */
    val body: String,
    val link: LinkedName?,
    /** Every tag: those in the text and those beside it. */
    val tags: List<String>,
    /** What wrote it, or empty. */
    val source: String,
)

/** The sheet over the tab. */
@Immutable
internal sealed interface JournalSheet {
    data class Journals(val choices: List<JournalChoice>) : JournalSheet

    data class Filter(val options: FilterOptions) : JournalSheet

    data class Editor(val editor: JournalEditorState) : JournalSheet

    data class Entry(val entry: EntryView) : JournalSheet
}

/** Something to say in a toast. */
@Immutable
internal sealed interface JournalNotice {
    data class Added(val name: String) : JournalNotice

    data object Saved : JournalNotice

    data object DateUpdated : JournalNotice

    data class Deleted(val name: String) : JournalNotice

    /** An entry was deleted; **Undo** brings [entry] back. */
    data class EntryDeleted(val entry: JournalEntry) : JournalNotice

    data class Refused(val problem: WriteProblem) : JournalNotice

    data class Failed(val storageFull: Boolean) : JournalNotice
}

/** A [notice] with its number, so the same words can be said twice. */
@Immutable
internal data class Noticed(val id: Int, val notice: JournalNotice)

/** Everything the Journal tab and its sheets show. */
@Immutable
internal data class JournalUiState(
    /** The entries have not been read yet: the header only. */
    val isReading: Boolean = true,
    /** The picked journal's name, or null for All journals. */
    val journalName: String? = null,
    val scope: JournalId? = null,
    /** How many entries the list holds, filters and search applied. */
    val count: Int = 0,
    val days: List<JournalDay> = emptyList(),
    val search: SearchState = SearchState(),
    val filters: List<ActiveFilter> = emptyList(),
    /** Null while there is something to show. */
    val emptiness: Emptiness? = null,
    val sheet: JournalSheet? = null,
    val notice: Noticed? = null,
) {
    /** A filter of the sheet is set: its circle is filled. */
    val isFiltered: Boolean get() = filters.isNotEmpty()

    /** The search circle is filled. */
    val isSearching: Boolean get() = search.open || search.text.isNotEmpty()

    /** Words or a filter leave entries out. */
    val narrows: Boolean get() = isFiltered || search.text.isNotEmpty()
}
