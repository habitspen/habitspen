package com.habitspen.core.data

import com.habitspen.core.database.toRow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test
import kotlin.test.assertIs

/**
 * Restoring and saving give what today's app gives for the same files, byte for byte
 * (`tooling/flutter-answers`, 04b §6).
 */
public class BackupFlutterTest {

    private fun answers(part: String): List<JsonObject> {
        val stream = checkNotNull(javaClass.getResourceAsStream("/flutter-answers/backup.json"))
        val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
        return Json.parseToJsonElement(text).jsonObject.getValue(part).jsonArray.map { it.jsonObject }
    }

    private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

    @Test
    public fun `every file today's app takes is restored and written as it writes it, CSV too`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cases = answers("files")
        assertEquals(8, cases.size)
        for (case in cases) {
            val name = case.text("name")
            withGuestStore(dispatcher) { store, _ ->
                store.restore(case.text("file"))
                case["deleted"]?.let { store.markDeleted(it.jsonObject) }
                assertEquals(case.text("written"), store.savedText(), name)
                // Reading the answers drops the byte-order mark today's app starts each CSV file with.
                assertEquals("\uFEFF" + case.text("habitsCsv"), store.habitsCsv(), name)
                assertEquals("\uFEFF" + case.text("journalCsv"), store.journalCsv(), name)
            }
        }
    }

    @Test
    public fun `a file the app wrote restores to the same file`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        for (case in answers("files")) {
            val written = case.text("written")
            withGuestStore(dispatcher) { store, _ ->
                store.restore(written)
                assertEquals(written, store.savedText(), case.text("name"))
            }
        }
    }

    @Test
    public fun `every file today's app refuses is refused and changes nothing`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cases = answers("refused")
        withGuestStore(dispatcher) { store, _ ->
            store.addTestHabit("Keep")
            val before = store.savedText()
            for (case in cases) {
                val result = store.backups.stageBackup(source(case.text("file")))
                val refused = assertIs<StageResult.Refused>(result, case.text("name"))
                assertEquals(FileProblem.NotABackup, refused.problem, case.text("name"))
            }
            assertEquals(before, store.savedText())
        }
    }

    // What a delete on the phone leaves behind: the row, marked, and others still naming it.
    private suspend fun HabitStore.markDeleted(tables: JsonObject) {
        fun gone(table: String): List<String> = tables[table]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }
        gate.turn {
            for (routine in reads.routines().filter { it.id.value in gone("categories") }) {
                routines.put(row = routine.toRow().copy(deleted = true), dirty = true)
            }
            for (group in reads.groups().filter { it.id.value in gone("habit_groups") }) {
                groups.put(row = group.toRow().copy(deleted = true), dirty = true)
            }
            for (habit in reads.habits().items.filter { it.id.value in gone("habits") }) {
                habits.put(row = habit.toRow().copy(deleted = true), dirty = true)
            }
            for (journal in reads.journals().filter { it.id.value in gone("journals") }) {
                journals.put(row = journal.toRow().copy(deleted = true), dirty = true)
            }
        }
    }
}
