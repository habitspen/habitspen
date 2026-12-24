package com.habitspen.feature.journal.tab

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.RoutineId

/** What is typed and picked in the journal editor. */
internal data class JournalDraft(
    val id: JournalId?,
    val name: String = "",
    val color: PaletteColor = PaletteColor.ORANGE,
    val question: EditorQuestion? = null,
    val problem: WriteProblem? = null,
    /** An answer is waited for: the editor takes no more taps. */
    val isBusy: Boolean = false,
)

/** Which sheet is over the tab. */
internal sealed interface OpenSheet {
    data object Journals : OpenSheet

    data object Filter : OpenSheet

    data class Editor(val draft: JournalDraft) : OpenSheet

    data class Entry(val id: JournalEntryId) : OpenSheet
}

/** What the person has done on the tab that the store doesn't keep. */
internal data class JournalSession(
    val search: SearchState = SearchState(),
    val mood: Mood? = null,
    val link: JournalLink? = null,
    val tag: String? = null,
    val sheet: OpenSheet? = null,
    val said: Int = 0,
    val notice: Noticed? = null,
) {
    /** This with [notice] to be shown. */
    fun telling(notice: JournalNotice): JournalSession = copy(said = said + 1, notice = Noticed(said + 1, notice))

    /** This with the editor's draft changed; unchanged when no editor is open. */
    fun editing(change: JournalDraft.() -> JournalDraft): JournalSession {
        val editor = sheet as? OpenSheet.Editor ?: return this
        return copy(sheet = OpenSheet.Editor(editor.draft.change()))
    }
}

/** This session after [event]; what an event writes is [JournalTabWrites]' work. */
internal fun JournalSession.after(event: JournalEvent): JournalSession = when (event) {
    JournalEvent.OpenJournals -> copy(sheet = OpenSheet.Journals)

    JournalEvent.OpenFilter -> copy(sheet = OpenSheet.Filter)

    JournalEvent.CloseSheet -> copy(sheet = null)

    is JournalEvent.OpenEntry -> copy(sheet = OpenSheet.Entry(event.entry))

    is JournalEvent.FilterByTag -> copy(sheet = null, tag = event.tag)

    is JournalEvent.FilterByLink -> copy(sheet = null, link = event.link)

    is JournalEvent.PickJournal -> copy(sheet = null)

    JournalEvent.OpenSearch -> copy(search = search.copy(open = true))

    JournalEvent.CloseSearch -> copy(search = search.copy(open = false))

    is JournalEvent.Search -> copy(search = search.copy(text = event.text))

    JournalEvent.LeftTab -> if (search.text.isEmpty()) copy(search = SearchState()) else this

    is JournalEvent.ToggleMood -> copy(mood = event.mood.takeIf { it != mood })

    is JournalEvent.ToggleLink -> copy(link = event.link.takeIf { it != link })

    is JournalEvent.ToggleTag -> copy(tag = event.tag.takeIf { it != tag })

    is JournalEvent.RemoveFilter -> without(event.filter)

    JournalEvent.ClearSheetFilters -> copy(mood = null, link = null, tag = null)

    JournalEvent.ClearAll -> copy(mood = null, link = null, tag = null, search = search.copy(text = ""))

    is JournalEvent.NoticeShown -> if (notice?.id == event.id) copy(notice = null) else this

    is JournalEvent.InEditor -> afterInEditor(event)

    // The ViewModel opens an editor; the others only write.
    is JournalEvent.OpenEditor,
    is JournalEvent.MoveEntry,
    is JournalEvent.DeleteEntry,
    is JournalEvent.UndoDelete,
    -> this
}

private fun JournalSession.without(filter: ActiveFilter): JournalSession = when (filter) {
    is ActiveFilter.OfMood -> copy(mood = null)
    is ActiveFilter.OfLink -> copy(link = null)
    is ActiveFilter.OfTag -> copy(tag = null)
}

private fun JournalSession.afterInEditor(event: JournalEvent.InEditor): JournalSession = when (event) {
    // The field already keeps it within the length.
    is JournalEvent.EditorName -> editing { copy(name = event.name, problem = null) }

    is JournalEvent.EditorColor -> editing { copy(color = event.color) }

    JournalEvent.EditorAskDelete -> editing { copy(question = EditorQuestion.DELETE) }

    JournalEvent.EditorKeep -> editing { copy(question = null) }

    JournalEvent.EditorDiscard -> copy(sheet = null)

    JournalEvent.EditorSave, JournalEvent.EditorClose, JournalEvent.EditorDelete -> this
}

private const val KEY_SEARCH = "journal.search"
private const val KEY_SEARCH_OPEN = "journal.searchOpen"
private const val KEY_MOOD = "journal.mood"
private const val KEY_LINK = "journal.link"
private const val KEY_TAG = "journal.tag"
private const val KEY_SHEET = "journal.sheet"
private const val KEY_DRAFT_ID = "journal.draft.id"
private const val KEY_DRAFT_NAME = "journal.draft.name"
private const val KEY_DRAFT_COLOR = "journal.draft.color"
private const val KEY_DRAFT_QUESTION = "journal.draft.question"

private const val SHEET_JOURNALS = "journals"
private const val SHEET_FILTER = "filter"
private const val SHEET_EDITOR = "editor"
private const val SHEET_ENTRY = "entry"
private const val KEY_ENTRY = "journal.entry"
private const val HABIT_PREFIX = "h:"
private const val ROUTINE_PREFIX = "r:"

/** Keeps what must be there again after Android closed the app. */
internal fun SavedStateHandle.keep(session: JournalSession) {
    this[KEY_SEARCH] = session.search.text
    this[KEY_SEARCH_OPEN] = session.search.open
    this[KEY_MOOD] = session.mood?.name
    this[KEY_LINK] = when (val link = session.link) {
        null -> null
        is JournalLink.ToHabit -> HABIT_PREFIX + link.habitId.value
        is JournalLink.ToRoutine -> ROUTINE_PREFIX + link.routineId.value
    }
    this[KEY_TAG] = session.tag
    this[KEY_SHEET] = when (session.sheet) {
        null -> null
        OpenSheet.Journals -> SHEET_JOURNALS
        OpenSheet.Filter -> SHEET_FILTER
        is OpenSheet.Editor -> SHEET_EDITOR
        is OpenSheet.Entry -> SHEET_ENTRY
    }
    this[KEY_ENTRY] = (session.sheet as? OpenSheet.Entry)?.id?.value
    val draft = (session.sheet as? OpenSheet.Editor)?.draft
    this[KEY_DRAFT_ID] = draft?.id?.value
    this[KEY_DRAFT_NAME] = draft?.name
    this[KEY_DRAFT_COLOR] = draft?.color?.wire
    this[KEY_DRAFT_QUESTION] = draft?.question?.name
}

/** The session [keep] wrote, or a new one. */
internal fun SavedStateHandle.restoredSession(): JournalSession = JournalSession(
    search = SearchState(open = get<Boolean>(KEY_SEARCH_OPEN) ?: false, text = get<String>(KEY_SEARCH).orEmpty()),
    mood = get<String>(KEY_MOOD)?.let { kept -> Mood.entries.firstOrNull { it.name == kept } },
    link = get<String>(KEY_LINK)?.let(::linkOf),
    tag = get<String>(KEY_TAG),
    sheet = when (get<String>(KEY_SHEET)) {
        SHEET_JOURNALS -> OpenSheet.Journals
        SHEET_FILTER -> OpenSheet.Filter
        SHEET_EDITOR -> OpenSheet.Editor(restoredDraft())
        SHEET_ENTRY -> get<String>(KEY_ENTRY)?.let { OpenSheet.Entry(JournalEntryId(it)) }
        else -> null
    },
)

private fun SavedStateHandle.restoredDraft(): JournalDraft = JournalDraft(
    id = get<String>(KEY_DRAFT_ID)?.let(::JournalId),
    name = get<String>(KEY_DRAFT_NAME).orEmpty(),
    color = PaletteColor.entries.firstOrNull { it.wire == get<String>(KEY_DRAFT_COLOR) } ?: PaletteColor.ORANGE,
    question = get<String>(KEY_DRAFT_QUESTION)?.let { kept -> EditorQuestion.entries.firstOrNull { it.name == kept } },
)

private fun linkOf(kept: String): JournalLink? = when {
    kept.startsWith(HABIT_PREFIX) -> JournalLink.ToHabit(HabitId(kept.removePrefix(HABIT_PREFIX)))
    kept.startsWith(ROUTINE_PREFIX) -> JournalLink.ToRoutine(RoutineId(kept.removePrefix(ROUTINE_PREFIX)))
    else -> null
}
