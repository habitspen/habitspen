package com.habitspen.core.importer

import com.habitspen.core.model.MissingData
import com.habitspen.core.testing.SharedFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val TABLES = listOf(
    "categories",
    "habits",
    "entries",
    "day_notes",
    "journals",
    "journal_entries",
    "journal_prompts",
)

// Records whose own ID another record points at: it is compared by the name instead.
private val NAMED = listOf("categories", "habits", "journals")

private val ALWAYS_DIFFERENT = setOf("updated_at")

// New IDs nothing points at.
private val OWN_ID_IS_RANDOM = setOf("journal_entries", "journal_prompts")

/**
 * What today's app makes of the same files (`tooling/flutter-answers/save_import_answers.dart`,
 * 04b §6): the same records, or the same refusal.
 */
public class FlutterImportAnswersTest {

    private fun resource(name: String): ByteArray {
        val stream = checkNotNull(javaClass.getResourceAsStream("/flutter-answers/$name")) { name }
        return stream.use { it.readBytes() }
    }

    // The cases made for this test, or those both apps share.
    private fun caseBytes(name: String): ByteArray =
        if (javaClass.getResource("/flutter-answers/imports/$name") == null) {
            Files.readAllBytes(SharedFiles.sharedFile("import-cases/$name"))
        } else {
            resource("imports/$name")
        }

    private fun answers(): List<JsonObject> {
        val text = resource("imports.json").toString(Charsets.UTF_8)
        return Json.parseToJsonElement(text).jsonObject.getValue("files").jsonArray.map { it.jsonObject }
    }

    @Test
    public fun `every file gives the records today's app gives`() {
        val cases = answers().filterNot { "refused" in it }
        assertTrue(cases.isNotEmpty())
        for (case in cases) {
            val name = case.textOf("file")
            val file = importBytes(caseBytes(name))
            val read = assertIs<ImportRead.Complete>(file.read, name)
            assertEquals(expected = case.textOf("label"), actual = read.label, message = name)
            assertEquals(expected = case.textOf("skipped").toInt(), actual = read.skippedRows, message = name)
            val theirs = normal(case)
            val ours = normal(Json.parseToJsonElement(written(file.sink)).jsonObject)
            for (table in TABLES) {
                val expected = theirs.getValue(table)
                assertEquals(expected = expected, actual = ours.getValue(table), message = "$name: $table")
            }
        }
    }

    @Test
    public fun `every file today's app refuses is refused for the same reason`() {
        val cases = answers().filter { "refused" in it }
        assertTrue(cases.isNotEmpty())
        for (case in cases) {
            val name = case.textOf("file")
            val file = importBytes(caseBytes(name))
            val refused = assertIs<ImportRead.Refused>(file.read, name)
            assertEquals(expected = case.textOf("refused"), actual = sentence(refused.problem), message = name)
        }
    }

    private fun written(sink: ListSink): String {
        val out = StringBuilder()
        val writer = BackupWriter(out, ANSWER_MOMENT)
        writer.start("2026-12-24T09:30:00+00:00")
        for (table in BackupTable.entries) {
            writer.beginTable(table)
            for (row in sink.rows(table)) assertTrue(writer.add(row), row.toString())
            writer.endTable()
        }
        writer.finish()
        return out.toString()
    }

    // Each table's rows as text, sorted, with what differs on every run taken out.
    private fun normal(file: JsonObject): Map<String, List<String>> {
        val names = HashMap<String, String>()
        for (table in NAMED) {
            for (row in rows(file, table)) names[row.textOf("id")] = "$table:${row.textOf("name")}"
        }
        return TABLES.associateWith { table ->
            val skipped = if (table in OWN_ID_IS_RANDOM) ALWAYS_DIFFERENT + "id" else ALWAYS_DIFFERENT
            rows(file, table).map { row ->
                row.filterKeys { it !in skipped }.toSortedMap()
                    .entries.joinToString { "${it.key}=${named(it.value, names)}" }
            }.sorted()
        }
    }

    // Today's app lists two rows for one habit and day; storing them, the later one wins (`putEntry`).
    private fun rows(file: JsonObject, table: String): List<JsonObject> {
        val rows = (file[table] as? JsonArray).orEmpty().map { it.jsonObject }
        return if (table != "entries") rows else rows.associateBy { it["habit_id"] to it["day"] }.values.toList()
    }

    private fun named(value: JsonElement, names: Map<String, String>): JsonElement = when {
        value is JsonArray -> JsonArray(value.map { named(it, names) })
        value is JsonPrimitive && value.isString -> JsonPrimitive(names[value.jsonPrimitive.content] ?: value.content)
        else -> value
    }

    // Today's app's own words for each refusal (04b §7).
    private fun sentence(problem: ImportProblem): String = when (problem) {
        ImportProblem.Unreadable, ImportProblem.SourceFailed -> "Could not read that file."

        ImportProblem.NotABackup -> "This file isn't a Habits Pen backup this app can read."

        ImportProblem.NotCheckmarks -> "This does not look like a Loop Checkmarks.csv file."

        ImportProblem.NoCheckmarksInZip -> "This ZIP archive does not contain Loop Checkmarks.csv."

        ImportProblem.UnknownColumns ->
            "Unrecognized CSV columns. Expected habits CSV (date,habit,routine,kind,value,note) " +
                "or journal CSV (date,journal,title,body,mood,tags)."

        is ImportProblem.NoData -> sentence(problem.what)

        is ImportProblem.TooMany -> "This file holds more than ${problem.max} ${problem.what}."
    }

    private fun sentence(missing: MissingData): String = when (missing) {
        MissingData.CSV_ROWS -> "This CSV file has no data rows."
        MissingData.HABIT_ROWS -> "No valid habit rows found in this CSV file."
        MissingData.JOURNAL_ROWS -> "No valid journal rows found in this CSV file."
        MissingData.CHECKMARK_ROWS -> "Loop Checkmarks.csv has no rows."
        MissingData.LOOP_HABITS -> "No habits found in Loop export."
    }
}
