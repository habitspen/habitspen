package com.habitspen.core.database

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Verifies that every table's `UPSERT` constant equals Flutter `local_db.dart`'s `_put` output
 * character for character (04 §10, ADR 0007). Parity: SY-01.
 */
public class UpsertSqlTest {

    private data class UpsertSpec(val table: String, val columns: List<String>, val key: String, val actualSql: String)

    @Test
    public fun `all eight upsert constants match Flutter local_db _put verbatim`() {
        for (spec in allUpsertSpecs()) {
            assertEquals(
                expected = flutterPut(spec.table, spec.columns, spec.key),
                actual = spec.actualSql,
                message = "UPSERT SQL mismatch for table ${spec.table}",
            )
        }
    }

    private fun flutterPut(table: String, columns: List<String>, key: String): String {
        val values = List(columns.size + 2) { "?" }.joinToString(", ")
        val keys = key.split(", ").toSet()
        val nonKeyCols = (columns + "dirty").filter { it !in keys }
        val updates = nonKeyCols.joinToString(", ") { col -> "$col = excluded.$col" }
        val differsParts = nonKeyCols.map { col -> "$table.$col IS NOT excluded.$col" } +
            "(excluded.known = 1 AND $table.known IS NOT 1)"
        val differs = differsParts.joinToString(" OR ")
        return "INSERT INTO $table (${columns.joinToString(", ")}, dirty, known) " +
            "VALUES ($values) ON CONFLICT ($key) DO UPDATE SET $updates, " +
            "known = CASE WHEN excluded.known = 1 THEN 1 ELSE $table.known END " +
            "WHERE $differs"
    }

    private fun allUpsertSpecs(): List<UpsertSpec> = coreUpsertSpecs() + journalUpsertSpecs()

    private fun coreUpsertSpecs(): List<UpsertSpec> = listOf(
        UpsertSpec(
            table = "categories",
            columns = listOf(
                "id", "name", "color", "position", "start_time", "end_time",
                "icon", "weekdays", "sound", "vibration", "updated_at", "deleted",
            ),
            key = "id",
            actualSql = RoutineSql.UPSERT,
        ),
        UpsertSpec(
            table = "groups",
            columns = listOf("id", "name", "position", "updated_at", "deleted"),
            key = "id",
            actualSql = GroupSql.UPSERT,
        ),
        UpsertSpec(
            table = "habits",
            columns = listOf(
                "id", "category_id", "category_ids", "group_id", "name", "description",
                "kind", "weight", "schedule", "reminder_time", "color", "icon",
                "tile_size", "position", "start_date", "archived_on", "updated_at", "deleted",
            ),
            key = "id",
            actualSql = HabitSql.UPSERT,
        ),
        UpsertSpec(
            table = "entries",
            columns = listOf("habit_id", "day", "value", "note", "updated_at", "deleted"),
            key = "habit_id, day",
            actualSql = EntrySql.UPSERT,
        ),
        UpsertSpec(
            table = "day_notes",
            columns = listOf("day", "note", "updated_at", "deleted"),
            key = "day",
            actualSql = DayNoteSql.UPSERT,
        ),
    )

    private fun journalUpsertSpecs(): List<UpsertSpec> = listOf(
        UpsertSpec(
            table = "journals",
            columns = listOf("id", "name", "color", "is_main", "position", "updated_at", "deleted"),
            key = "id",
            actualSql = JournalSql.UPSERT,
        ),
        UpsertSpec(
            table = "journal_entries",
            columns = listOf(
                "id", "day", "entry_at", "title", "body", "journal_id", "mood", "tags",
                "habit_id", "category_id", "prompt_text", "source_label", "updated_at", "deleted",
            ),
            key = "id",
            actualSql = JournalEntrySql.UPSERT,
        ),
        UpsertSpec(
            table = "journal_prompts",
            columns = listOf("id", "text", "position", "updated_at", "deleted"),
            key = "id",
            actualSql = JournalPromptSql.UPSERT,
        ),
    )
}
