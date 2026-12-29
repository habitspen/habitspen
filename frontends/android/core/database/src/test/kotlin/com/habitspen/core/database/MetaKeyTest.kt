package com.habitspen.core.database

import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies every key of 04 §3.1 is in [MetaKey] once, observable vs bookkeeping classification
 * (04c §5), and wipe + VACUUM semantics (04 §7). Parity: SY-01.
 */
public class MetaKeyTest {

    @Test
    public fun `every 04 §3_1 meta key appears exactly once with matching observable and wipe flags`() {
        val wireKeys = MetaKey.entries.map { it.wire }
        assertEquals(wireKeys.size, wireKeys.toSet().size, "Duplicate MetaKey wire values")
        assertEquals(EXPECTED_ALL_KEYS, wireKeys.toSet())
        assertEquals(
            EXPECTED_BOOKKEEPING_KEYS,
            MetaKey.entries.filter { !it.observable }.map { it.wire }.toSet(),
        )
        assertEquals(
            EXPECTED_ALL_KEYS - EXPECTED_BOOKKEEPING_KEYS,
            MetaKey.entries.filter { it.observable }.map { it.wire }.toSet(),
        )
        assertEquals(
            EXPECTED_KEPT_ACROSS_WIPE,
            MetaKey.KEPT_ACROSS_WIPE.map { it.wire }.toSet(),
        )

        for (key in MetaKey.entries) {
            assertEquals(key, MetaKey.fromWire(key.wire))
        }
        assertNull(MetaKey.fromWire("unknown_future_key"))
    }

    private companion object {
        val EXPECTED_ALL_KEYS: Set<String> = setOf(
            "mode",
            "user_id",
            "user_email",
            "user_name",
            "server_url",
            "cursor",
            "database_id",
            "fresh_start",
            "initial_sync",
            "guest_move",
            "guest_pending_email",
            "sign_in_emails",
            "theme",
            "hp_accent",
            "celebrations",
            "reduce_motion",
            "haptics",
            "app_lock",
            "welcome_seen",
            "today_completed_folded",
            "today_folded_groups",
            "tiles_folded_groups",
            "last_journal_id",
            "scroll_limit",
            "wipe_pending",
            "vacuum_after_wipe",
        )

        val EXPECTED_BOOKKEEPING_KEYS: Set<String> = setOf(
            "cursor",
            "database_id",
            "fresh_start",
            "initial_sync",
            "guest_move",
            "wipe_pending",
            "vacuum_after_wipe",
        )

        val EXPECTED_KEPT_ACROSS_WIPE: Set<String> = setOf(
            "server_url",
            "theme",
            "hp_accent",
            "celebrations",
            "reduce_motion",
            "haptics",
            "welcome_seen",
            "today_completed_folded",
            "today_folded_groups",
            "tiles_folded_groups",
            "scroll_limit",
        )
    }

    @Test
    public fun `wipe keeps device settings, clears account and app_lock, vacuums deleted text, and truncates WAL`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            TempHabitsDb.open(io = dispatcher).use { temp ->
                val secretMarker = "PRIVATE_JOURNAL_MARKER_987654321"
                val gate = temp.gate(writer = dispatcher)
                gate.turn {
                    meta.set(MetaKey.THEME, "glass")
                    meta.set(MetaKey.HP_ACCENT, "green")
                    meta.set(MetaKey.SERVER_URL, "https://web.habitspen.com")
                    meta.set(MetaKey.WELCOME_SEEN, "1")
                    meta.set(MetaKey.MODE, "guest")
                    meta.set(MetaKey.USER_ID, "u-1")
                    meta.set(MetaKey.APP_LOCK, "on")
                    meta.set(MetaKey.WIPE_PENDING, "delete_guest_data")
                    journalEntries.put(
                        JournalEntry(
                            id = JournalEntryId("je-secret"),
                            journalId = null,
                            day = LocalDate.of(2026, 12, 22),
                            entryAt = Instant.ofEpochMilli(1_700_000_000_000L),
                            body = secretMarker,
                            updatedAt = 1L,
                        ),
                        dirty = true,
                    )
                }

                val problem = gate.exclusive {
                    tx { wipeKeepingSettings() }
                    checkpointAndVacuum()
                }
                assertNull(problem)

                val metaAfter = temp.db.readOnReader { allMeta() }
                assertEquals("glass", metaAfter[MetaKey.THEME.wire])
                assertEquals("green", metaAfter[MetaKey.HP_ACCENT.wire])
                assertEquals("https://web.habitspen.com", metaAfter[MetaKey.SERVER_URL.wire])
                assertEquals("1", metaAfter[MetaKey.WELCOME_SEEN.wire])
                assertNull(metaAfter[MetaKey.MODE.wire])
                assertNull(metaAfter[MetaKey.USER_ID.wire])
                assertNull(metaAfter[MetaKey.APP_LOCK.wire])
                assertNull(metaAfter[MetaKey.WIPE_PENDING.wire])
                assertNull(temp.db.readOnReader { journalEntry(JournalEntryId("je-secret")) })

                val walLength = if (temp.walFile.exists()) temp.walFile.length() else 0L
                assertEquals(0L, walLength, "WAL must be truncated to 0 bytes after wipe vacuum")

                val dbText = String(temp.file.readBytes(), StandardCharsets.ISO_8859_1)
                assertFalse(dbText.contains(secretMarker), "VACUUM must remove deleted journal text from file bytes")
                assertTrue(temp.db.isOpen)
            }
        }
}
