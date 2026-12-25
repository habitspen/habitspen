package com.habitspen.core.syncprotocol

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Every shape against answers of the real server (SY-02), recorded with
 * `scripts/test_live_sync.py --kotlin --record`.
 */
public class ShapesTest {

    private fun recorded(name: String): String =
        checkNotNull(ShapesTest::class.java.getResource("/answers/$name.json")) { "No answer '$name'" }.readText()

    private fun <T> read(name: String, shape: DeserializationStrategy<T>): T =
        WireJson.reading.decodeFromString(shape, recorded(name))

    /** Every field the server sends of a row is one this app has, and goes back as it came. */
    private fun <T> assertNothingLost(name: String, field: String, shape: KSerializer<T>) {
        val changes = WireJson.reading.parseToJsonElement(recorded(name)).jsonObject.getValue("changes")
        val rows = changes.jsonObject.getValue(field).jsonArray
        assertTrue(rows.isNotEmpty(), "No $field were recorded")
        for (row in rows) {
            val again = WireJson.writing.encodeToJsonElement(shape, WireJson.reading.decodeFromJsonElement(shape, row))
            assertEquals(expected = row, actual = again)
        }
    }

    @Test
    public fun `rows of every table come and go unchanged`() {
        assertNothingLost(name = "sync-all", field = "categories", shape = CategoryWire.serializer())
        assertNothingLost(name = "sync-all", field = "groups", shape = GroupWire.serializer())
        assertNothingLost(name = "sync-all", field = "habits", shape = HabitWire.serializer())
        assertNothingLost(name = "sync-all", field = "entries", shape = EntryWire.serializer())
        assertNothingLost(name = "sync-all", field = "day_notes", shape = DayNoteWire.serializer())
        assertNothingLost(name = "sync-all", field = "journals", shape = JournalWire.serializer())
        assertNothingLost(name = "sync-all", field = "journal_prompts", shape = PromptWire.serializer())
        assertNothingLost(name = "sync-all", field = "journal_entries", shape = JournalEntryWire.serializer())
    }

    @Test
    public fun `an answer to an upload names what was refused`() {
        val reply = read("sync-upload", SyncReply.serializer())

        val refused = reply.rejected.single()
        assertEquals(expected = "entries" to 1, actual = refused.table to refused.index)
        assertEquals(expected = "unknown_habit", actual = refused.reason)
        assertEquals(expected = "Habit not found", actual = refused.message)
        assertNull(refused.server)
        assertNull(reply.restart)
        assertFalse(reply.more)
        assertEquals(expected = "resend", actual = reply.database.afterRestore)
    }

    @Test
    public fun `an answer with fields left out takes the defaults`() {
        val reply = WireJson.reading.decodeFromString(
            SyncReply.serializer(),
            """{"cursor": 4, "database": {"id": "d"}, "changes": {"habits": [], "groups": null}, "new_field": [1]}""",
        )

        assertEquals(expected = SyncReply(cursor = 4, database = DatabaseWire("d")), actual = reply)
        assertEquals(expected = 0, actual = reply.changes.count)
    }

    @Test
    public fun `an answer without its cursor or database is not an answer`() {
        for (answer in listOf("""{"cursor": 4}""", """{"database": {"id": "d"}}""", "[]", "<html>")) {
            assertThrows<SerializationException> {
                WireJson.reading.decodeFromString(SyncReply.serializer(), answer)
            }
        }
    }

    @Test
    public fun `what was taken away is sent as null, and known only when it is`() {
        val sent = WireJson.writing.encodeToJsonElement(HabitWire.serializer(), Samples.habit) as JsonObject
        val known = WireJson.writing.encodeToString(HabitWire.serializer(), Samples.habit.copy(known = true))

        for (name in listOf("reminder_time", "group_id", "category_id", "archived_on")) {
            assertEquals<JsonElement?>(expected = JsonNull, actual = sent[name], message = name)
        }
        assertFalse("known" in sent)
        assertTrue(""""known":true""" in known)
    }

    @Test
    public fun `the account's answers are read`() {
        assertEquals(
            expected = ServerFeatures(signup = true, email = true),
            actual = read("features", ServerFeatures.serializer()),
        )
        val logIn = read("log-in", LogInReply.serializer())
        assertEquals(expected = "recorded-token", actual = logIn.token)
        assertEquals(
            expected = UserWire(id = 1, email = "live-test@example.com", signInEmails = false),
            actual = logIn.user,
        )
        assertEquals(expected = "Robin", actual = read("rename", UserWire.serializer()).displayName)
        assertEquals(expected = logIn.user, actual = read("me", UserWire.serializer()))
        val device = read("devices", ListSerializer(DeviceWire.serializer())).single()
        assertEquals(
            expected = Triple(first = "Android phone", second = "android", third = true),
            actual = Triple(first = device.deviceName, second = device.platform, third = device.current),
        )
        val activity = read("activity", ActivityPage.serializer())
        assertTrue(activity.items.isNotEmpty() && activity.items.all { it.title.isNotEmpty() && it.at > 0 })
    }

    @Test
    public fun `the answers about AI are read`() {
        val key = read("new-key", NewKeyReply.serializer())
        val asked = PermissionsWire(canWriteHabits = false, canReadJournal = true)

        assertEquals(expected = "recorded-secret", actual = key.secret)
        assertEquals(expected = "Desk" to asked, actual = key.connection.name to key.connection.permissions)
        assertEquals(
            expected = asked.copy(canWriteJournal = true),
            actual = read("permission", ConnectionWire.serializer()).permissions,
        )
        val list = read("connections", ConnectionsReply.serializer())
        assertEquals(expected = 20 to key.connection.id, actual = list.maxConnections to list.connections.single().id)
        assertEquals(
            expected = PermissionsWire(),
            actual = WireJson.reading.decodeFromString(PermissionsWire.serializer(), "{}"),
        )
    }

    @Test
    public fun `the lists for the check for room are read`() {
        assertEquals(expected = 2, actual = read("habits", ListSerializer(AccountHabit.serializer())).size)
        assertEquals(expected = 1, actual = read("routines", ListSerializer(AccountItem.serializer())).size)
        assertEquals(
            expected = "Health",
            actual = read("groups", ListSerializer(AccountGroup.serializer())).single().name,
        )
        assertEquals(
            expected = 1,
            actual = read("journals", ListSerializer(AccountJournal.serializer())).count { it.isMain },
        )
        assertEquals(expected = 1, actual = read("prompts", ListSerializer(AccountItem.serializer())).size)
        val page = read("journal-page", AccountJournalPage.serializer())
        assertEquals(
            expected = Triple(1, 1, false),
            actual = Triple(first = page.items.size, second = page.total, third = page.hasMore),
        )
    }
}
