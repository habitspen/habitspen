package com.habitspen.feature.journal.tab

import com.habitspen.core.data.JournalRow
import com.habitspen.core.data.Snapshot
import com.habitspen.core.domain.limits.MAX_JOURNAL_NAME
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.codePointLength
import com.habitspen.core.model.entryTime
import com.habitspen.core.model.journalDayLabel
import com.habitspen.core.model.mergeEntryTags
import com.habitspen.core.model.trimWhiteSpace
import java.time.Clock
import java.time.LocalDate
import kotlin.math.roundToInt

/** What leaves entries out of the list. [hits] is what the search found, null while nothing is searched. */
internal data class Picks(
    val mood: Mood? = null,
    val link: JournalLink? = null,
    val tag: String? = null,
    val hits: Set<JournalEntryId>? = null,
)

/** The list for one journal and one set of [Picks]: the part of the tab that reading the file gives. */
internal data class JournalList(
    val scope: Journal?,
    val days: List<JournalDay>,
    val count: Int,
    /** Every tag of the journal in view, by alphabet. */
    val tags: List<String>,
    /** How many entries each journal holds. */
    val entriesOf: Map<JournalId?, Int>,
)

/**
 * The picked journal as one state of the data gives it, whatever is searched for or picked: with
 * thousands of entries, days and cards are worked out once and not at every letter.
 */
internal class JournalBook(snapshot: Snapshot, rows: List<JournalRow>, private val today: LocalDate, clock: Clock) {
    // A journal that is gone leaves All journals in view.
    private val scope = snapshot.journals.firstOrNull { it.id == snapshot.meta.lastJournalId }
    private val inScope = if (scope == null) rows else rows.filter { it.journal == scope.id }
    private val cards = CardBuilder(snapshot = snapshot, clock = clock, saysJournal = scope == null)
    private val built = HashMap<JournalEntryId, EntryCard>()
    private val done = if (inScope.isEmpty()) {
        emptyMap()
    } else {
        daysDone(snapshot = snapshot, first = inScope.last().day, last = inScope.first().day)
    }
    private val tags = inScope.flatMapTo(sortedSetOf()) { it.tags }.toList()
    private val entriesOf = rows.groupingBy { it.journal }.eachCount()

    /** The entries that [picks] leave in, day by day, newest first. */
    fun list(picks: Picks): JournalList {
        val shown = inScope.filter { it.isIn(picks) }
        val days = shown.groupBy { it.day }.map { (day, entries) ->
            JournalDay(
                day = day,
                label = journalDayLabel(day, today),
                done = done[day],
                entries = entries.map { row -> built.getOrPut(row.id) { cards.card(row) } },
            )
        }
        return JournalList(scope = scope, days = days, count = shown.size, tags = tags, entriesOf = entriesOf)
    }
}

private fun JournalRow.isIn(picks: Picks): Boolean = (picks.mood == null || mood == picks.mood) &&
    (picks.link == null || link == picks.link) &&
    (picks.tag == null || picks.tag in tags) &&
    (picks.hits == null || id in picks.hits)

/** What each day from [first] to [last] reached, of those that had something due. */
private fun daysDone(snapshot: Snapshot, first: LocalDate, last: LocalDate): Map<LocalDate, DayDone> {
    val done = HashMap<LocalDate, DayDone>()
    for (point in snapshot.scores(start = first, end = last)) {
        val score = point.totals.score
        if (score != null && point.totals.due > 0) {
            done[point.day] = DayDone(
                percent = score.roundToInt(),
                complete = point.totals.complete,
                due = point.totals.due,
            )
        }
    }
    return done
}

private class CardBuilder(snapshot: Snapshot, private val clock: Clock, saysJournal: Boolean) {
    private val habits = snapshot.habits.associate { it.id to it.name }
    private val routines = snapshot.routines.associate { it.id to it.name }

    /** Under All journals, with more than one, an entry says which it is in; not for the main one. */
    private val journals: Map<JournalId, String> = if (saysJournal && snapshot.journals.size > 1) {
        snapshot.journals.filterNot { it.isMain }.associate { it.id to it.name }
    } else {
        emptyMap()
    }

    fun card(row: JournalRow): EntryCard {
        val link = row.link
        return EntryCard(
            id = row.id,
            time = entryTime(row.entryAt, clock, padded = false),
            mood = row.mood,
            title = row.title.trimWhiteSpace(),
            prompt = row.promptText,
            preview = row.preview,
            habit = (link as? JournalLink.ToHabit)?.let { habits[it.habitId] },
            routine = (link as? JournalLink.ToRoutine)?.let { routines[it.routineId] },
            tags = row.tagsNotInBody,
            journalName = row.journal?.let { journals[it] },
            source = row.sourceLabel,
        )
    }
}

/** The whole tab: [list] is null until the entries are read, [opened] until the open one is. */
internal fun journalState(
    snapshot: Snapshot,
    list: JournalList?,
    session: JournalSession,
    opened: EntryView?,
): JournalUiState {
    val scope = list?.scope ?: snapshot.journals.firstOrNull { it.id == snapshot.meta.lastJournalId }
    val filters = listOfNotNull(
        session.mood?.let(ActiveFilter::OfMood),
        session.link?.let { ActiveFilter.OfLink(it, snapshot.nameOf(it)) },
        session.tag?.let(ActiveFilter::OfTag),
    )
    val narrows = filters.isNotEmpty() || session.search.text.isNotEmpty()
    return JournalUiState(
        isReading = list == null,
        journalName = scope?.name,
        scope = scope?.id,
        count = list?.count ?: 0,
        days = list?.days.orEmpty(),
        search = session.search,
        filters = filters,
        emptiness = when {
            list == null || list.count > 0 -> null
            narrows -> Emptiness.NO_MATCHES
            else -> Emptiness.NO_ENTRIES
        },
        sheet = when (val open = session.sheet) {
            null -> null

            // Only the entry asked for: the one before may still be at hand.
            is OpenSheet.Entry -> opened?.takeIf { it.id == open.id }?.let(JournalSheet::Entry)

            OpenSheet.Journals, OpenSheet.Filter, is OpenSheet.Editor -> sheetState(
                snapshot = snapshot,
                list = list,
                session = session,
                sheet = open,
            )
        },
        notice = session.notice,
    )
}

private fun Snapshot.nameOf(link: JournalLink): String? = when (link) {
    is JournalLink.ToHabit -> habits.firstOrNull { it.id == link.habitId }?.name
    is JournalLink.ToRoutine -> routines.firstOrNull { it.id == link.routineId }?.name
}

private fun sheetState(
    snapshot: Snapshot,
    list: JournalList?,
    session: JournalSession,
    sheet: OpenSheet,
): JournalSheet? = when (sheet) {
    OpenSheet.Journals -> JournalSheet.Journals(journalChoices(snapshot, list))

    OpenSheet.Filter -> JournalSheet.Filter(
        FilterOptions(
            mood = session.mood,
            link = session.link,
            tag = session.tag,
            links = linkChoices(snapshot),
            tags = list?.tags.orEmpty(),
        ),
    )

    is OpenSheet.Editor -> editorState(snapshot, list, sheet.draft)?.let(JournalSheet::Editor)

    is OpenSheet.Entry -> null
}

/** [entry] as its sheet shows it. */
internal fun entryView(snapshot: Snapshot, entry: JournalEntry, clock: Clock): EntryView {
    val today = LocalDate.now(clock)
    // An entry from before there were journals belongs to the main one.
    val journal = snapshot.journals.firstOrNull { it.id == entry.journalId }
        ?: snapshot.journals.firstOrNull { it.isMain }
    return EntryView(
        id = entry.id,
        day = entry.day,
        today = today,
        title = entry.title.trimWhiteSpace(),
        dayLabel = journalDayLabel(entry.day, today),
        time = entryTime(entry.entryAt, clock, padded = true),
        mood = entry.mood,
        journalName = journal?.name,
        journalColor = journal?.color,
        prompt = entry.promptText,
        body = entry.body,
        link = entry.link?.let { snapshot.linked(it) },
        tags = mergeEntryTags(entry.body, entry.tags),
        source = entry.sourceLabel,
    )
}

private fun Snapshot.linked(link: JournalLink): LinkedName? = when (link) {
    is JournalLink.ToHabit -> habits.firstOrNull { it.id == link.habitId }?.let { LinkedName(link, it.name, it.color) }

    is JournalLink.ToRoutine ->
        routines.firstOrNull { it.id == link.routineId }?.let { LinkedName(link, it.name, it.color) }
}

private fun journalChoices(snapshot: Snapshot, list: JournalList?): List<JournalChoice> {
    val picked = list?.scope?.id
    val all = JournalChoice(
        id = null,
        name = "",
        color = null,
        count = list?.entriesOf?.values?.sum() ?: 0,
        selected = picked == null,
    )
    return listOf(all) + snapshot.journals.map { journal ->
        JournalChoice(
            id = journal.id,
            name = journal.name,
            color = journal.color,
            count = list?.entriesOf?.get(journal.id) ?: 0,
            selected = picked == journal.id,
        )
    }
}

/** The habits that aren't archived, then the Routines. */
private fun linkChoices(snapshot: Snapshot): List<LinkChoice> = snapshot.habits.filterNot { it.isArchived }
    .map { LinkChoice(JournalLink.ToHabit(it.id), it.name, it.color) } +
    snapshot.routines.map { LinkChoice(JournalLink.ToRoutine(it.id), it.name, it.color) }

/** Changed from what is stored; a new journal counts as changed once it has a name. */
internal fun isDirty(draft: JournalDraft, snapshot: Snapshot?): Boolean {
    val name = draft.name.trimWhiteSpace()
    val stored = snapshot?.journals?.firstOrNull { it.id == draft.id }
    return if (stored == null) {
        name.isNotEmpty()
    } else {
        name != stored.name.trimWhiteSpace() || draft.color != stored.color
    }
}

/** The editor knows from the store whether it may be saved, and goes when its journal has. */
private fun editorState(snapshot: Snapshot, list: JournalList?, draft: JournalDraft): JournalEditorState? {
    val stored = snapshot.journals.firstOrNull { it.id == draft.id }
    if (draft.id != null && stored == null) return null
    val name = draft.name.trimWhiteSpace()
    val dirty = isDirty(draft, snapshot)
    return JournalEditorState(
        id = draft.id,
        name = draft.name,
        color = draft.color,
        isMain = stored?.isMain == true,
        entries = list?.entriesOf?.get(draft.id) ?: 0,
        canSave = !draft.isBusy && dirty && name.isNotEmpty() && name.codePointLength() <= MAX_JOURNAL_NAME,
        dirty = dirty,
        question = draft.question,
        problem = draft.problem,
    )
}
