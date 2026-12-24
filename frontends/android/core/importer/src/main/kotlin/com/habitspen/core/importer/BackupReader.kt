package com.habitspen.core.importer

import com.habitspen.core.model.BackupRecord
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

private const val TOP_NAME_MAX = 128
private const val TOP_TEXT_MAX = 1_048_576

/** How reading a file ended. Nothing is thrown across this border. */
public sealed interface BackupRead {
    /** Every row went into the sink. */
    public data object Complete : BackupRead

    /** Not a Habits Pen backup this app can read: the text, a rule or a ceiling. */
    public data object Unreadable : BackupRead

    /** Bytes that aren't UTF-8. */
    public data object NotText : BackupRead

    /** The source stopped giving the file. */
    public data object SourceFailed : BackupRead
}

/** Where a reader puts the records, one at a time. */
public class BackupSink(
    /** Forgets what a list held: one named twice in a file counts only the last time. */
    public val clear: (table: BackupTable) -> Unit,
    /** Keeps a record; false when its key is already there, which makes the file unreadable. */
    public val add: (record: BackupRecord) -> Boolean,
)

/**
 * Reads and checks a backup file in one pass, handing each live row to [sink] and forgetting it
 * (04b §3.2). Checks that need the whole file (links between rows, one main journal) are the
 * sink's owner's.
 */
public class BackupReader(private val moment: BackupMoment, private val sink: BackupSink) {
    private val broken = HashSet<BackupTable>()
    private var format: String? = null
    private var version: String? = null

    /** Reads [input] to its end; [onRow] is called before each row, to stop or to look around. */
    public fun read(input: InputStream, onRow: () -> Unit = {}): BackupRead {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            read(InputStreamReader(input, decoder), onRow)
        } catch (_: CharacterCodingException) {
            BackupRead.NotText
        } catch (_: JsonBroken) {
            BackupRead.Unreadable
        } catch (_: IOException) {
            BackupRead.SourceFailed
        }
    }

    private fun read(source: Reader, onRow: () -> Unit): BackupRead {
        val json = JsonPull(source)
        json.skipByteOrderMark()
        if (json.kind() != JsonKind.OBJECT) return BackupRead.Unreadable
        json.enterObject()
        var isFirst = true
        while (true) {
            val name = json.nextName(isFirst = isFirst, maxLength = TOP_NAME_MAX) ?: break
            isFirst = false
            readMember(json, name, onRow)
        }
        json.expectEnd()
        return if (isOurs() && broken.isEmpty()) BackupRead.Complete else BackupRead.Unreadable
    }

    private fun isOurs(): Boolean {
        val number = version?.toLongOrNull() ?: return false
        return format == BACKUP_FORMAT && number in 1L..BACKUP_VERSION.toLong()
    }

    private fun readMember(json: JsonPull, name: String, onRow: () -> Unit) {
        val table = BackupTable.entries.firstOrNull { it.key == name }
        when {
            table != null -> readTable(json, table, onRow)
            name == BackupFields.FORMAT -> format = textOrSkip(json)
            name == BackupFields.VERSION -> version = numberOrSkip(json)
            else -> json.skipValue()
        }
    }

    private fun textOrSkip(json: JsonPull): String? {
        if (json.kind() == JsonKind.STRING) return json.string(TOP_TEXT_MAX)
        json.skipValue()
        return null
    }

    private fun numberOrSkip(json: JsonPull): String? {
        if (json.kind() == JsonKind.NUMBER) return json.number()
        json.skipValue()
        return null
    }

    // A missing list, or null, is an empty one.
    private fun readTable(json: JsonPull, table: BackupTable, onRow: () -> Unit) {
        sink.clear(table)
        broken.remove(table)
        val kind = json.kind()
        if (kind != JsonKind.ARRAY) {
            if (kind != JsonKind.NULL) broken.add(table)
            json.skipValue()
            return
        }
        json.enterArray()
        var rows = 0
        var isFirst = true
        while (json.nextElement(isFirst)) {
            isFirst = false
            rows++
            if (rows > table.maxRows) throw JsonBroken()
            onRow()
            if (json.kind() != JsonKind.OBJECT || table in broken) {
                broken.add(table)
                json.skipValue()
            } else {
                keep(table, json.readRow(fieldsOf(table)))
            }
        }
    }

    private fun keep(table: BackupTable, row: Map<String, FieldValue>) {
        try {
            val deleted = row.present(BackupFields.DELETED)
            if (deleted == FieldValue.Flag(true)) return
            required(deleted == null || deleted is FieldValue.Flag)
            required(sink.add(parse(table, row)))
        } catch (_: BadRow) {
            broken.add(table)
        }
    }

    private fun parse(table: BackupTable, row: Map<String, FieldValue>): BackupRecord = when (table) {
        BackupTable.ROUTINES -> BackupRecord.OfRoutine(routineOf(row, moment))
        BackupTable.GROUPS -> BackupRecord.OfGroup(groupOf(row, moment))
        BackupTable.HABITS -> BackupRecord.OfHabit(habitOf(row, moment))
        BackupTable.ENTRIES -> BackupRecord.OfEntry(entryOf(row, moment))
        BackupTable.DAY_NOTES -> BackupRecord.OfDayNote(dayNoteOf(row, moment))
        BackupTable.JOURNALS -> BackupRecord.OfJournal(journalOf(row, moment))
        BackupTable.JOURNAL_ENTRIES -> BackupRecord.OfJournalEntry(journalEntryOf(row, moment))
        BackupTable.PROMPTS -> BackupRecord.OfPrompt(promptOf(row, moment))
    }

    private fun fieldsOf(table: BackupTable): Set<String> = when (table) {
        BackupTable.ROUTINES -> ROUTINE_FIELDS
        BackupTable.GROUPS -> GROUP_FIELDS
        BackupTable.HABITS -> HABIT_FIELDS
        BackupTable.ENTRIES -> ENTRY_FIELDS
        BackupTable.DAY_NOTES -> DAY_NOTE_FIELDS
        BackupTable.JOURNALS -> JOURNAL_FIELDS
        BackupTable.JOURNAL_ENTRIES -> JOURNAL_ENTRY_FIELDS
        BackupTable.PROMPTS -> PROMPT_FIELDS
    }
}
