package com.habitspen.core.importer

import com.habitspen.core.model.CountedThing
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

private const val END_SIZE = 22
private const val MB = 1_048_576

private fun zipOf(vararg members: Pair<String, ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        for ((name, data) in members) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(data)
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

private fun checkmarks(): Pair<String, ByteArray> = "Checkmarks.csv" to "Date,Read\n2026-12-01,2\n".toByteArray()

/** Files made to take memory or time stop at a ceiling (04b §3.4). */
public class HostileFileTest {

    private fun problem(bytes: ByteArray): ImportProblem = assertIs<ImportRead.Refused>(importBytes(bytes).read).problem

    private fun unreadable(bytes: ByteArray) {
        assertEquals(expected = ImportProblem.Unreadable, actual = problem(bytes))
    }

    // Changes one field of the first directory record, or of the end record.
    private fun patched(zip: ByteArray, signature: Int, offset: Int, value: Int): ByteArray {
        val copy = zip.copyOf()
        val buffer = ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN)
        val at = (0..copy.size - Int.SIZE_BYTES).first { buffer.getInt(it) == signature }
        buffer.putShort(at + offset, value.toShort())
        return copy
    }

    @Test
    public fun `64 columns are read and 65 are not`() {
        val header = "date,habit" + ",x".repeat(62)
        assertIs<ImportRead.Complete>(importText("$header\n2026-12-01,Read\n").read)
        unreadable("$header,x\n2026-12-01,Read\n".toByteArray())
    }

    @Test
    public fun `a huge cell keeps only its start`() {
        val note = "n".repeat(2 * MB)
        val file = importText(listOf("date,habit,note", "2026-12-01,Read,\"$note\"").joinToString("\n"))
        assertIs<ImportRead.Complete>(file.read)
    }

    @Test
    public fun `a number too long to be one is nothing`() {
        val file = importText("date,habit,kind,value\n2026-12-01,Read,percent,${"0".repeat(500)}5\n")
        assertIs<ImportRead.Complete>(file.read)
    }

    @Test
    public fun `one journal entry too many is refused`() {
        val rows = "2026-12-01,x\n".repeat(50_001)
        val expected = ImportProblem.TooMany(max = 50_000, what = CountedThing.JOURNAL_ENTRIES)
        assertEquals(expected = expected, actual = problem("date,body\n$rows".toByteArray()))
    }

    @Test
    public fun `a Loop export with two thousand habits is refused`() {
        val header = "Date" + (1..2_000).joinToString("") { ",h$it" }
        unreadable("$header\n2026-12-01\n".toByteArray())
    }

    @Test
    public fun `a plain ZIP is read`() {
        assertIs<ImportRead.Complete>(importBytes(zipOf(checkmarks())).read)
    }

    @Test
    public fun `a ZIP that unpacks past 50 MB is refused`() {
        val huge = ByteArray(51 * MB) { '\n'.code.toByte() }
        unreadable(zipOf("Checkmarks.csv" to huge))
    }

    @Test
    public fun `a ZIP that is locked, packed another way, too full or cut short is refused`() {
        val zip = zipOf(checkmarks())
        val directory = 0x02014b50
        // The flag of a password, then a packing method nothing here reads.
        unreadable(patched(zip, signature = directory, offset = 8, value = 1))
        unreadable(patched(zip, signature = directory, offset = 10, value = 12))
        // An end record that claims more members than a Loop export could hold.
        unreadable(patched(zip, signature = 0x06054b50, offset = 10, value = 2_000))
        unreadable(zip.copyOf(zip.size - END_SIZE))
    }

    @Test
    public fun `a read that is stopped stops`() {
        val rows = "2026-12-01,Read\n".repeat(5_000)
        var seen = 0
        assertFailsWith<InterruptedException> {
            importBytes("date,habit\n$rows".toByteArray()) { if (++seen == 100) throw InterruptedException() }
        }
    }
}
