package com.habitspen.core.importer

import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** How a file was read, and what went into the sink. */
internal class Imported(val read: ImportRead, val sink: ListSink)

internal val ANSWER_TODAY: LocalDate = LocalDate.of(2026, 12, 24)

internal val ANSWER_NOW: Long = Instant.parse("2026-12-24T09:30:00Z").toEpochMilli()

internal fun answerStamp(): ImportStamp = ImportStamp(
    moment = ANSWER_MOMENT,
    today = ANSWER_TODAY,
    now = ANSWER_NOW,
    newId = { UUID.randomUUID().toString() },
)

/** Reads [bytes] the way a picked file is read: JSON straight from the source, the rest from a copy. */
internal fun importBytes(bytes: ByteArray, onRow: () -> Unit = {}): Imported {
    val sink = ListSink()
    val importer = FileImporter(ImportSink(records = sink.sink, put = sink::put), answerStamp())
    if (startsLikeJson(bytes.inputStream())) {
        return Imported(importer.readJson(bytes.inputStream(), onRow), sink)
    }
    val file = File.createTempFile("habitspen-import-", ".picked")
    return try {
        file.writeBytes(bytes)
        Imported(importer.readFile(file, onRow), sink)
    } finally {
        file.delete()
    }
}

internal fun importText(text: String): Imported = importBytes(text.toByteArray(Charsets.UTF_8))
