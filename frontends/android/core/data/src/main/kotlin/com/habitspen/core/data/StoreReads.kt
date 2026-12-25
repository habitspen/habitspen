package com.habitspen.core.data

import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.SnapshotReads
import com.habitspen.core.domain.journal.MoodFigures
import com.habitspen.core.domain.journal.MoodMark
import com.habitspen.core.domain.journal.moodFigures
import com.habitspen.core.model.Entry
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.Mood
import com.habitspen.core.model.codePointLength
import com.habitspen.core.model.containsFolded
import com.habitspen.core.model.extractInlineTags
import com.habitspen.core.model.foldCase
import com.habitspen.core.model.mergeEntryTags
import com.habitspen.core.model.parseWireDay
import com.habitspen.core.model.takeCodePoints
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.Instant
import java.time.LocalDate

private const val PREVIEW_CODE_POINTS = 600

/**
 * What is read from `habits.db` when a screen asks, because the [Snapshot] doesn't hold it: entry
 * texts and notes (`stage-c.md §3.2`, 04 §8.1). Screens read again when [Snapshot.journalRevision]
 * or [Snapshot.notesRevision] changes.
 */
public class StoreReads internal constructor(private val db: HabitsDb, private val snapshot: () -> Snapshot?) {
    /** Every entry as a list shows it, newest first. No whole text is kept. */
    public suspend fun journalRows(): List<JournalRow> {
        val context = currentCoroutineContext()
        return db.readOnReader {
            val main = mainJournal()
            val rows = ArrayList<JournalRow>()
            journal.forEachEntry { entry ->
                context.ensureActive()
                rows.add(rowOf(entry, main))
            }
            rows
        }
    }

    /**
     * The entries that hold [query] in their title, text or question, or in a tag, capitals left
     * out of account. It reads one entry at a time and stops at once when cancelled.
     */
    public suspend fun searchJournal(query: String): Set<JournalEntryId> {
        val context = currentCoroutineContext()
        val wanted = query.trimWhiteSpace().foldCase()
        val wantedTag = wanted.removePrefix("#")
        return db.readOnReader {
            val found = LinkedHashSet<JournalEntryId>()
            journal.forEachEntry { entry ->
                context.ensureActive()
                if (matches(entry, wanted, wantedTag)) found.add(entry.id)
            }
            found
        }
    }

    /** One entry with its whole text, or null once it is gone. */
    public suspend fun journalEntry(id: JournalEntryId): JournalEntry? = db.readOnReader { journalEntry(id) }

    /** How many entries [day] has. */
    public suspend fun journalEntryCount(day: LocalDate): Int = db.readOnReader { journal.entryCountOn(day) }

    /** The entries linked to [habit], newest first. */
    public suspend fun journalEntriesOf(habit: HabitId): List<JournalEntry> =
        db.readOnReader { journal.entriesOf(habit) }

    /** The days of [habit] that carry a note, newest first. */
    public suspend fun notesOf(habit: HabitId): List<Entry> = db.readOnReader {
        journal.notesOf(habit).filter { it.note.trimWhiteSpace().isNotEmpty() }
    }

    /** The mood card for the [days] before [today] and today itself. */
    public suspend fun moodFigures(today: LocalDate, days: Int): MoodFigures {
        val first = today.minusDays(days.toLong())
        val marks = db.readOnReader {
            journal.moods(first, today).mapNotNull { row ->
                val day = parseWireDay(row.day) ?: return@mapNotNull null
                MoodMark(JournalEntryId(row.id), day, Instant.ofEpochMilli(row.entryAt), Mood.fromWire(row.mood))
            }
        }
        val yesterday = today.minusDays(1)
        // A stretch that starts today has no finished day to score yet.
        val scored = if (first.isAfter(yesterday)) null else snapshot()
        val scores = scored?.scores(start = first, end = yesterday).orEmpty()
        return moodFigures(marks = marks, scores = scores, today = today)
    }

    private fun SnapshotReads.mainJournal(): JournalId? = journals().firstOrNull { it.isMain }?.id

    private fun rowOf(entry: JournalEntry, main: JournalId?): JournalRow {
        val inText = extractInlineTags(entry.body).toHashSet()
        val isCut = entry.body.codePointLength() > PREVIEW_CODE_POINTS
        return JournalRow(
            id = entry.id,
            journal = entry.journalId ?: main,
            day = entry.day,
            entryAt = entry.entryAt,
            title = entry.title,
            preview = if (isCut) entry.body.takeCodePoints(PREVIEW_CODE_POINTS) else entry.body,
            isCut = isCut,
            mood = entry.mood,
            tags = mergeEntryTags(entry.body, entry.tags),
            tagsNotInBody = entry.tags.filterNot { it in inText },
            link = entry.link,
            promptText = entry.promptText,
            sourceLabel = entry.sourceLabel,
        )
    }

    private fun matches(entry: JournalEntry, wanted: String, wantedTag: String): Boolean = wanted.isEmpty() ||
        entry.title.containsFolded(wanted) ||
        entry.body.containsFolded(wanted) ||
        entry.promptText.containsFolded(wanted) ||
        (mayBeTagged(entry, wanted, wantedTag) && mergeEntryTags(entry.body, entry.tags).any { wantedTag in it })

    /** Says no where no tag can match, as reading the tags out of a text costs more than finding a word in it. */
    private fun mayBeTagged(entry: JournalEntry, wanted: String, wantedTag: String): Boolean =
        entry.tags.any { wantedTag in it } || (wantedTag != wanted && entry.body.containsFolded(wantedTag))
}
