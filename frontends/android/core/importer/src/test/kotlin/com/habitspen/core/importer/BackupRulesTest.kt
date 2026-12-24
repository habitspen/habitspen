package com.habitspen.core.importer

import com.habitspen.core.model.BackupRecord
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test

private const val CHANGED = """"updated_at":1790000000000"""

private fun id(number: Int): String =
    "00000000-0000-4000-8000-${number.toString().padStart(length = 12, padChar = '0')}"

private fun habitFile(routines: Int): String {
    val ids = List(routines) { "\"${id(it)}\"" }.joinToString(",")
    return """{"format":"habits-pen-backup","version":2,"habits":[{"id":"${id(999)}","name":"a","kind":"check",""" +
        """"category_ids":[$ids],"start_date":"2026-01-05",""" +
        """"schedule":[{"start":"2026-01-05","weekdays":127}],$CHANGED}]}"""
}

/** Rules of the file that today's app's answers don't reach (04b §3.2, §6). */
public class BackupRulesTest {

    @Test
    public fun `a habit keeps up to 128 routines in their order, and no more`() {
        for (count in listOf(100, 101, 128)) {
            val sink = ListSink()
            assertEquals(BackupRead.Complete, read(habitFile(count), sink), "$count")
            val habit = (sink.rows(BackupTable.HABITS).single() as BackupRecord.OfHabit).value
            assertEquals(List(count) { id(it) }, habit.routineIds.map { it.value })
        }
        assertEquals(BackupRead.Unreadable, read(habitFile(129)))
    }

    @Test
    public fun `one byte order mark is passed over, two are not`() {
        val mark = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val file = """{"format":"habits-pen-backup","version":1}""".toByteArray()
        assertEquals(BackupRead.Complete, read(file))
        assertEquals(BackupRead.Complete, read(mark + file))
        assertEquals(BackupRead.Unreadable, read(mark + mark + file))
    }

    @Test
    public fun `a version outside 1 and 2 is unreadable`() {
        for (version in listOf("0", "3", "-1", "1.0", "1e0", "\"1\"", "null", "99999999999999999999")) {
            val file = """{"format":"habits-pen-backup","version":$version}"""
            assertEquals(BackupRead.Unreadable, read(file), version)
        }
    }
}
