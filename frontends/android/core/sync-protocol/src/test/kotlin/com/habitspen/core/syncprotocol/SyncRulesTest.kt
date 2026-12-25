package com.habitspen.core.syncprotocol

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What an answer means and what becomes of a refused row (SY-03, SY-04, C17). */
public class SyncRulesTest {

    private fun reply(database: String, afterRestore: String = "resend", restart: String? = null) =
        SyncReply(cursor = 1, database = DatabaseWire(id = database, afterRestore = afterRestore), restart = restart)

    private fun refused(reason: String, server: JsonObject? = null) =
        RejectionWire(table = "entries", index = 0, reason = reason, message = "No.", server = server)

    @Test
    public fun `another database wins over everything else in the answer`() {
        assertEquals(expected = ReplyMeaning.CHANGES, actual = SyncRules.meaningOf(reply("a"), knownDatabase = "a"))
        assertEquals(
            expected = ReplyMeaning.SEND_ALL_AGAIN,
            actual = SyncRules.meaningOf(reply("b"), knownDatabase = "a"),
        )
        assertEquals(
            expected = ReplyMeaning.SEND_ALL_AGAIN,
            actual = SyncRules.meaningOf(reply("b"), knownDatabase = null),
        )
        assertEquals(
            expected = ReplyMeaning.KEEP_UNSENT,
            actual = SyncRules.meaningOf(reply(database = "b", afterRestore = "discard"), knownDatabase = "a"),
        )
        assertEquals(
            expected = ReplyMeaning.READ_ALL_AGAIN,
            actual = SyncRules.meaningOf(reply("a", restart = "purged"), "a"),
        )
        assertEquals(
            expected = ReplyMeaning.SEND_ALL_AGAIN,
            actual = SyncRules.meaningOf(reply("b", restart = "purged"), "a"),
        )
        assertEquals(expected = ReplyMeaning.CHANGES, actual = SyncRules.meaningOf(reply("a", restart = "later"), "a"))
    }

    @Test
    public fun `a refused row goes, and the person is told`() {
        assertEquals(
            expected = Refusal.Remove(told = true),
            actual = SyncRules.settle(Samples.entry(1), refused("invalid"), false),
        )
        assertEquals(
            expected = Refusal.Remove(told = true),
            actual = SyncRules.settle(Samples.habit, refused("purged"), false),
        )
    }

    @Test
    public fun `a deletion the server had forgotten is not told`() {
        val deletion = Samples.habit.copy(deleted = true)

        assertEquals(
            expected = Refusal.Remove(told = false),
            actual = SyncRules.settle(deletion, refused("purged"), false),
        )
    }

    @Test
    public fun `the server's copy replaces the phone's, in every table`() {
        for (row in Samples.oneOfEach) {
            val refusal = SyncRules.settle(row, refused("invalid", server = jsonOf(row)), parentKeptHere = false)
            assertEquals(expected = Refusal.Replace(row = row, told = true), actual = refusal)
        }
    }

    @Test
    public fun `what the account has no room for stays here, with what belongs to it`() {
        assertEquals(expected = Refusal.KeepHere, actual = SyncRules.settle(Samples.habit, refused("quota"), false))
        assertFalse(Refusal.KeepHere.told)
        assertEquals(
            expected = Refusal.KeepHere,
            actual = SyncRules.settle(Samples.entry(1), refused("unknown_habit"), true),
        )
        assertEquals(
            expected = Refusal.Remove(true),
            actual = SyncRules.settle(Samples.entry(1), refused("unknown_habit"), false),
        )
        assertEquals(
            expected = Refusal.Remove(true),
            actual = SyncRules.settle(Samples.entry(1), refused("invalid_value"), true),
        )
    }

    @Test
    public fun `a copy that can't be read fails the round, and the row is not lost`() {
        val broken = buildJsonObject { put("id", JsonPrimitive("h")) }

        assertThrows<SerializationException> { SyncRules.settle(Samples.habit, refused("invalid", broken), false) }
    }

    @Test
    public fun `the newer change wins, the server's when both are as new`() {
        assertTrue(SyncRules.takesServerRow(phoneUnsent = false, phoneAt = 9, serverAt = 1))
        assertTrue(SyncRules.takesServerRow(phoneUnsent = true, phoneAt = 5, serverAt = 5))
        assertFalse(SyncRules.takesServerRow(phoneUnsent = true, phoneAt = 6, serverAt = 5))
    }

    @Test
    public fun `a table is found by its name`() {
        assertEquals(expected = SyncTable.DAY_NOTES, actual = SyncTable.of("day_notes"))
        assertNull(SyncTable.of("widgets"))
    }

    private fun jsonOf(row: WireRow): JsonObject = with(WireJson.writing) {
        when (row) {
            is CategoryWire -> encodeToJsonElement(CategoryWire.serializer(), row)
            is GroupWire -> encodeToJsonElement(GroupWire.serializer(), row)
            is HabitWire -> encodeToJsonElement(HabitWire.serializer(), row)
            is EntryWire -> encodeToJsonElement(EntryWire.serializer(), row)
            is DayNoteWire -> encodeToJsonElement(DayNoteWire.serializer(), row)
            is JournalWire -> encodeToJsonElement(JournalWire.serializer(), row)
            is PromptWire -> encodeToJsonElement(PromptWire.serializer(), row)
            is JournalEntryWire -> encodeToJsonElement(JournalEntryWire.serializer(), row)
        } as JsonObject
    }
}
