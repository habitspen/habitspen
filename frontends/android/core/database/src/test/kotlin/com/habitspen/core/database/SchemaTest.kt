package com.habitspen.core.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test

/**
 * Verifies that a freshly created `habits.db` matches 04 §3 (tables, columns, types, NOT NULL,
 * defaults, primary keys, indexes, and `user_version = 1`). Parity: SY-01.
 */
public class SchemaTest {

    private data class ColumnSpec(
        val name: String,
        val type: String,
        val notNull: Boolean,
        val defaultValue: String?,
        val pkOrder: Int,
    )

    @Test
    public fun `fresh database matches exact 04 §3 schema, indexes, and user_version`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            temp.db.close()
            val conn = BundledSQLiteDriver().open(temp.file.path, SQLITE_OPEN_READONLY)
            try {
                assertEquals(Schema.LATEST_VERSION, readSingleInt(conn, "PRAGMA user_version"))
                assertEquals(
                    setOf(
                        "categories",
                        "groups",
                        "habits",
                        "entries",
                        "day_notes",
                        "journals",
                        "journal_entries",
                        "journal_prompts",
                        "meta",
                    ),
                    readUserTables(conn),
                )
                assertEquals(expectedColumns(), readAllTableColumns(conn))
                assertEquals(
                    mapOf(
                        "entries_by_day" to listOf("day"),
                        "journal_entries_by_day" to listOf("day", "entry_at"),
                        "journal_entries_by_habit" to listOf("habit_id"),
                        "journal_entries_by_journal" to listOf("journal_id", "day", "entry_at"),
                    ),
                    readNamedIndexes(conn),
                )
            } finally {
                conn.close()
            }
        }
    }

    private fun readSingleInt(conn: androidx.sqlite.SQLiteConnection, sql: String): Int =
        conn.prepare(sql).use { stmt -> if (stmt.step()) stmt.getInt(0) else -1 }

    private fun readUserTables(conn: androidx.sqlite.SQLiteConnection): Set<String> =
        conn.prepare("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'").use { stmt ->
            val names = LinkedHashSet<String>()
            while (stmt.step()) {
                names.add(stmt.getText(0))
            }
            names
        }

    private fun readAllTableColumns(conn: androidx.sqlite.SQLiteConnection): Map<String, List<ColumnSpec>> {
        val tables = readUserTables(conn)
        return tables.associateWith { table ->
            conn.prepare("PRAGMA table_info($table)").use { stmt ->
                val cols = ArrayList<ColumnSpec>()
                while (stmt.step()) {
                    cols.add(
                        ColumnSpec(
                            name = stmt.getText(1),
                            type = stmt.getText(2),
                            notNull = stmt.getInt(3) == 1,
                            defaultValue = if (stmt.isNull(4)) null else stmt.getText(4),
                            pkOrder = stmt.getInt(5),
                        ),
                    )
                }
                cols
            }
        }
    }

    private fun readNamedIndexes(conn: androidx.sqlite.SQLiteConnection): Map<String, List<String>> {
        val indexNames = conn.prepare(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND name NOT LIKE 'sqlite_autoindex_%'",
        ).use { stmt ->
            val out = ArrayList<String>()
            while (stmt.step()) {
                out.add(stmt.getText(0))
            }
            out
        }
        return indexNames.associateWith { indexName ->
            conn.prepare("PRAGMA index_info($indexName)").use { stmt ->
                val cols = ArrayList<String>()
                while (stmt.step()) {
                    cols.add(stmt.getText(2))
                }
                cols
            }
        }
    }

    private fun textCol(name: String, notNull: Boolean = true, defaultValue: String? = null, pkOrder: Int = 0) =
        ColumnSpec(
            name = name,
            type = "TEXT",
            notNull = notNull,
            defaultValue = defaultValue,
            pkOrder = pkOrder,
        )

    private fun intCol(name: String, defaultValue: String? = null) = ColumnSpec(
        name = name,
        type = "INTEGER",
        notNull = true,
        defaultValue = defaultValue,
        pkOrder = 0,
    )

    private fun syncColumns(): List<ColumnSpec> = listOf(
        intCol("updated_at"),
        intCol("deleted"),
        intCol("dirty"),
        intCol("known", defaultValue = "0"),
    )

    private fun expectedColumns(): Map<String, List<ColumnSpec>> = coreTableColumns() + journalAndMetaColumns()

    private fun coreTableColumns(): Map<String, List<ColumnSpec>> = mapOf(
        "categories" to listOf(
            textCol("id", pkOrder = 1),
            textCol("name"),
            textCol("color"),
            intCol("position"),
            textCol("start_time", notNull = false),
            textCol("end_time", notNull = false),
            textCol("icon", defaultValue = "''"),
            intCol("weekdays", defaultValue = "127"),
            textCol("sound", defaultValue = "'chime'"),
            textCol("vibration", defaultValue = "'pulse'"),
        ) + syncColumns(),
        "groups" to listOf(
            textCol("id", pkOrder = 1),
            textCol("name"),
            intCol("position", defaultValue = "0"),
        ) + syncColumns(),
        "habits" to listOf(
            textCol("id", pkOrder = 1),
            textCol("category_id", notNull = false),
            textCol("category_ids", defaultValue = "'[]'"),
            textCol("group_id", notNull = false),
            textCol("name"),
            textCol("description"),
            textCol("kind"),
            intCol("weight"),
            textCol("schedule"),
            textCol("reminder_time", notNull = false),
            textCol("color"),
            textCol("icon", defaultValue = "''"),
            textCol("tile_size", defaultValue = "'compact'"),
            intCol("position"),
            textCol("start_date"),
            textCol("archived_on", notNull = false),
        ) + syncColumns(),
        "entries" to listOf(
            textCol("habit_id", pkOrder = 1),
            textCol("day", pkOrder = 2),
            intCol("value"),
            textCol("note"),
        ) + syncColumns(),
        "day_notes" to listOf(
            textCol("day", pkOrder = 1),
            textCol("note"),
        ) + syncColumns(),
    )

    private fun journalAndMetaColumns(): Map<String, List<ColumnSpec>> = mapOf(
        "journals" to listOf(
            textCol("id", pkOrder = 1),
            textCol("name"),
            textCol("color", defaultValue = "'orange'"),
            intCol("is_main", defaultValue = "0"),
            intCol("position", defaultValue = "0"),
        ) + syncColumns(),
        "journal_entries" to listOf(
            textCol("id", pkOrder = 1),
            textCol("journal_id", notNull = false),
            textCol("day"),
            intCol("entry_at"),
            textCol("title", defaultValue = "''"),
            textCol("body"),
            textCol("mood", notNull = false),
            textCol("tags", defaultValue = "'[]'"),
            textCol("habit_id", notNull = false),
            textCol("category_id", notNull = false),
            textCol("prompt_text", defaultValue = "''"),
            textCol("source_label", defaultValue = "''"),
        ) + syncColumns(),
        "journal_prompts" to listOf(
            textCol("id", pkOrder = 1),
            textCol("text"),
            intCol("position"),
        ) + syncColumns(),
        "meta" to listOf(
            textCol("key", pkOrder = 1),
            textCol("value"),
        ),
    )
}
