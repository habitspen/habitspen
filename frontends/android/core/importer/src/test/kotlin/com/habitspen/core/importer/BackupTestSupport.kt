package com.habitspen.core.importer

import com.habitspen.core.model.BackupRecord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** The moment at which the files in `flutter-answers/` were read and written. */
internal val ANSWER_MOMENT: BackupMoment = BackupMoment.of(
    nowMillis = LocalDateTime.of(2026, 12, 24, 9, 30).toInstant(ZoneOffset.UTC).toEpochMilli(),
    utcToday = LocalDate.of(2026, 12, 24),
    localToday = LocalDate.of(2026, 12, 24),
)

internal fun backupAnswers(part: String): List<JsonObject> {
    val stream = checkNotNull(BackupMoment::class.java.getResourceAsStream("/flutter-answers/backup.json"))
    val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
    return Json.parseToJsonElement(text).jsonObject.getValue(part).jsonArray.map { it.jsonObject }
}

internal fun JsonObject.textOf(key: String): String = getValue(key).jsonPrimitive.content

/** Keeps what a reader hands over, list by list, refusing a key twice as the stage does. */
internal class ListSink {
    private val tables = BackupTable.entries.associateWith { LinkedHashMap<String, BackupRecord>() }

    val sink: BackupSink = BackupSink(clear = ::clear, add = ::add)

    private fun clear(table: BackupTable) {
        tables.getValue(table).clear()
    }

    fun add(record: BackupRecord): Boolean {
        val table = BackupTable.entries.first { it.kind == record.kind() }
        return tables.getValue(table).putIfAbsent(record.key(), record) == null
    }

    /** As the stage does for an import: over what has the same key; true when the key is new. */
    fun put(record: BackupRecord): Boolean {
        val table = BackupTable.entries.first { it.kind == record.kind() }
        return tables.getValue(table).put(record.key(), record) == null
    }

    fun rows(table: BackupTable): List<BackupRecord> = tables.getValue(table).values.toList()

    private fun BackupRecord.kind() = when (this) {
        is BackupRecord.OfRoutine -> BackupTable.ROUTINES.kind
        is BackupRecord.OfGroup -> BackupTable.GROUPS.kind
        is BackupRecord.OfHabit -> BackupTable.HABITS.kind
        is BackupRecord.OfEntry -> BackupTable.ENTRIES.kind
        is BackupRecord.OfDayNote -> BackupTable.DAY_NOTES.kind
        is BackupRecord.OfJournal -> BackupTable.JOURNALS.kind
        is BackupRecord.OfJournalEntry -> BackupTable.JOURNAL_ENTRIES.kind
        is BackupRecord.OfPrompt -> BackupTable.PROMPTS.kind
    }

    private fun BackupRecord.key(): String = when (this) {
        is BackupRecord.OfRoutine -> value.id.toString()
        is BackupRecord.OfGroup -> value.id.toString()
        is BackupRecord.OfHabit -> value.id.toString()
        is BackupRecord.OfEntry -> "${value.habitId} ${value.day}"
        is BackupRecord.OfDayNote -> value.day.toString()
        is BackupRecord.OfJournal -> value.id.toString()
        is BackupRecord.OfJournalEntry -> value.id.toString()
        is BackupRecord.OfPrompt -> value.id.toString()
    }
}

internal fun read(bytes: ByteArray, sink: ListSink = ListSink()): BackupRead =
    BackupReader(ANSWER_MOMENT, sink.sink).read(bytes.inputStream())

internal fun read(text: String, sink: ListSink = ListSink()): BackupRead = read(text.toByteArray(Charsets.UTF_8), sink)
