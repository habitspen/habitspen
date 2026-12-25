package com.habitspen.core.syncprotocol

import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What goes into one upload (SY-02, stage-e-sync.md §4). */
public class UploadChunksTest {

    @Test
    public fun `an upload takes 500 rows and not one more`() {
        val chunk = UploadChunk()
        repeat(MAX_UPLOAD_ROWS) { assertTrue(chunk.add(Samples.entry(it))) }

        assertTrue(chunk.isFull)
        assertFalse(chunk.add(Samples.group))
        assertEquals(expected = MAX_UPLOAD_ROWS, actual = chunk.toRows().count)
    }

    @Test
    public fun `an upload stays within 512 KB as it is sent`() {
        val chunk = UploadChunk()
        var number = 0
        // Letters of three bytes, so that counting letters in place of bytes would be seen.
        while (chunk.add(Samples.entry(number, note = "€".repeat(5_000)))) number++

        val sent = WireJson.writing.encodeToString(SyncRows.serializer(), chunk.toRows()).encodeToByteArray().size
        assertTrue(sent in 480 * 1024..MAX_UPLOAD_BYTES + 200, "sent $sent bytes in $number rows")
    }

    @Test
    public fun `a row bigger than a whole upload goes alone`() {
        val big = Samples.journalEntry.copy(body = "a".repeat(MAX_UPLOAD_BYTES))
        val chunk = UploadChunk()

        assertTrue(chunk.add(big))
        assertTrue(chunk.isFull)
        assertFalse(chunk.add(Samples.entry(1)))
        val second = UploadChunk().apply { add(Samples.entry(1)) }
        assertFalse(second.add(big))
    }

    @Test
    public fun `every table has its list, in the server's order`() {
        val chunk = UploadChunk()
        Samples.oneOfEach.forEach(chunk::add)
        val rows = chunk.toRows()

        assertEquals(expected = 8, actual = chunk.count)
        assertEquals(expected = Samples.oneOfEach, actual = SyncTable.entries.flatMap(rows::rows))
        val names = WireJson.reading.parseToJsonElement(WireJson.writing.encodeToString(SyncRows.serializer(), rows))
        assertEquals(
            expected = SyncTable.entries.map { it.wire },
            actual = (names as JsonObject).keys.toList(),
        )
    }
}
