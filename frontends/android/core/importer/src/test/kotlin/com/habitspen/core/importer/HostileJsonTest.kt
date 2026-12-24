package com.habitspen.core.importer

import org.junit.jupiter.api.Assertions.assertEquals
import java.io.IOException
import java.io.InputStream
import kotlin.test.Test

private const val HEAD = """{"format":"habits-pen-backup","version":2"""

/** A file made to break the reader ends as "unreadable", never as a crash (04b §3.2). */
public class HostileJsonTest {

    private fun unreadable(text: String) {
        assertEquals(BackupRead.Unreadable, read(text), text.take(80))
    }

    @Test
    public fun `a file cut short anywhere is unreadable`() {
        val whole = backupAnswers("files").first { it.textOf("name") == "one of everything" }.textOf("file")
        val end = whole.trimEnd().length
        for (length in 0 until end) unreadable(whole.take(length))
    }

    @Test
    public fun `broken JSON is unreadable`() {
        val tails = listOf(
            ",}",
            ""","groups":[1,]}""",
            ""","groups":[,]}""",
            "} x",
            "}{}",
            ""","x":tru}""",
            ""","x":01}""",
            ""","x":1.}""",
            ""","x":+1}""",
            ""","x":.5}""",
            ""","x":1e}""",
            ""","x":-}""",
            ""","x":"\q"}""",
            ""","x":"\u12"}""",
            ""","x":"\u12g4"}""",
            ""","x":"a${'\n'}b"}""",
            ""","x":'a'}""",
            ""","x" 1}""",
            ",x:1}",
            ""","x":}""",
        )
        for (tail in tails) unreadable(HEAD + tail)
    }

    @Test
    public fun `deep nesting, long names and long numbers are unreadable, not a full memory`() {
        unreadable(HEAD + ""","x":""" + "[".repeat(100_000) + "]".repeat(100_000) + "}")
        unreadable(HEAD + ""","x":""" + """{"a":""".repeat(100_000) + "1" + "}".repeat(100_000) + "}")
        unreadable(HEAD + ""","""" + "n".repeat(1_000) + """":1}""")
        unreadable("""{"version":""" + "9".repeat(1_000) + "}")
        // A value nobody keeps is only passed over, however long it is.
        assertEquals(BackupRead.Complete, read("""$HEAD,"x":""" + "9".repeat(1_000_000) + "}"))
    }

    @Test
    public fun `a list longer than its ceiling is unreadable`() {
        val rows = List(BackupTable.GROUPS.maxRows + 1) { """{"deleted":true}""" }.joinToString(",")
        unreadable("""$HEAD,"groups":[$rows]}""")
    }

    @Test
    public fun `bytes that are not UTF-8 are not text`() {
        val bytes = """$HEAD,"x":"""".toByteArray() + byteArrayOf(0xC3.toByte(), 0x28) + """"}""".toByteArray()
        assertEquals(BackupRead.NotText, read(bytes))
    }

    @Test
    public fun `a byte order mark, unknown parts, a null list and a list named twice are fine`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        assertEquals(BackupRead.Complete, read(bom + "$HEAD}".toByteArray()))
        assertEquals(BackupRead.Complete, read("""$HEAD,"x":{"a":[null,false,-1.5E+3,"\/\b\f"]}}"""))
        val group = """{"id":"00000000-0000-4000-8000-000000000002","name":"a","updated_at":1790000000000}"""
        val sink = ListSink()
        assertEquals(BackupRead.Complete, read("""$HEAD,"groups":[$group],"groups":null}""", sink))
        assertEquals(0, sink.rows(BackupTable.GROUPS).size)
        assertEquals(BackupRead.Complete, read("""$HEAD,"groups":[1],"groups":[$group]}""", sink))
        assertEquals(1, sink.rows(BackupTable.GROUPS).size)
    }

    @Test
    public fun `a source that stops giving the file is told apart from a bad file`() {
        val source = object : InputStream() {
            override fun read(): Int = throw IOException("gone")
        }
        assertEquals(BackupRead.SourceFailed, BackupReader(ANSWER_MOMENT, ListSink().sink).read(source))
    }
}
