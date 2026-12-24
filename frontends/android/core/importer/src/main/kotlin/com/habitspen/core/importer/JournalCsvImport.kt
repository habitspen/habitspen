package com.habitspen.core.importer

import com.habitspen.core.domain.limits.MAX_ENTRY_BODY
import com.habitspen.core.domain.limits.MAX_ENTRY_TITLE
import com.habitspen.core.domain.limits.MAX_JOURNAL_NAME
import com.habitspen.core.model.BackupRecord
import com.habitspen.core.model.CountedThing
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.MissingData
import com.habitspen.core.model.Mood
import com.habitspen.core.model.foldCase
import com.habitspen.core.model.normalizeTags
import com.habitspen.core.model.takeCodePoints
import com.habitspen.core.model.trimWhiteSpace
import java.time.LocalTime
import java.time.ZoneOffset

private const val LABEL = "Journal CSV"
private const val MAIN_NAME = "journal"

// Commas and Dart's `\s`: U+0085 isn't in it.
private val TAG_GAPS =
    Regex("""[,\t\n\u000B\f\r \u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000\uFEFF]+""")

/** The journal (04b §5.5). "Journal" in any capitals, or no name, is the main journal. */
internal class JournalCsvImport(
    private val columns: CsvColumns,
    private val sink: ImportSink,
    private val stamp: ImportStamp,
) {
    private val journals = HashMap<String, JournalId>()
    private var entries = 0
    private var skipped = 0

    fun read(first: List<String>, rows: CsvReader, onRow: () -> Unit): ImportRead {
        var row: List<String>? = first
        while (row != null) {
            onRow()
            val problem = take(row)
            if (problem != null) return refused(problem)
            row = rows.nextRow()
        }
        if (entries == 0) return refused(ImportProblem.NoData(MissingData.JOURNAL_ROWS))
        return ImportRead.Complete(label = LABEL, skippedRows = skipped)
    }

    private fun take(row: List<String>): ImportProblem? {
        val day = csvDay(columns.cell(row, "date").orEmpty().trimWhiteSpace(), stamp.moment)
        val body = columns.cell(row, "body").orEmpty().trimWhiteSpace()
        if (day == null || body.isEmpty()) {
            skipped++
            return null
        }
        if (entries >= ceilingOf(CountedThing.JOURNAL_ENTRIES)) return tooMany(CountedThing.JOURNAL_ENTRIES)
        val name = columns.cell(row, "journal").orEmpty().trimWhiteSpace()
        val isMain = name.isEmpty() || name.foldCase() == MAIN_NAME
        val journal = if (isMain) null else journalOf(name)
        if (!isMain && journal == null) return tooMany(CountedThing.JOURNALS)
        val entry = JournalEntry(
            id = JournalEntryId(stamp.newId()),
            journalId = journal,
            day = day,
            entryAt = day.atTime(LocalTime.NOON).toInstant(ZoneOffset.UTC),
            body = body.takeCodePoints(MAX_ENTRY_BODY),
            title = columns.cell(row, "title").orEmpty().trimWhiteSpace().takeCodePoints(MAX_ENTRY_TITLE),
            mood = moodOf(columns.cell(row, "mood")),
            tags = normalizeTags(columns.cell(row, "tags").orEmpty().split(TAG_GAPS)),
            updatedAt = stamp.now,
        )
        sink.add(BackupRecord.OfJournalEntry(entry))
        entries++
        return null
    }

    private fun moodOf(cell: String?): Mood? {
        val word = cell?.trimWhiteSpace()?.foldCase()
        return Mood.entries.firstOrNull { it.wire == word }
    }

    // Null when there is no room for another journal.
    private fun journalOf(name: String): JournalId? {
        val key = nameKey(name)
        val known = journals[key]
        if (known != null || journals.size >= ceilingOf(CountedThing.JOURNALS)) return known
        val id = JournalId(stamp.newId())
        val journal = Journal(
            id = id,
            name = name.takeCodePoints(MAX_JOURNAL_NAME),
            position = journals.size + 1,
            updatedAt = stamp.now,
        )
        sink.add(BackupRecord.OfJournal(journal))
        journals[key] = id
        return id
    }
}
