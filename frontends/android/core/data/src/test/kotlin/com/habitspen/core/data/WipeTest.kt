package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalPrompt
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.PromptId
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.ThemeId
import com.habitspen.core.testing.TempHabitsDb
import com.habitspen.core.testing.noServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SIMULATED_WIPE_STOP = "Simulated process stop during wipe"

/**
 * Verifies [HabitStore.wipe] stopped at each step and reopened: kept device settings survive,
 * all 9 tables are emptied, `-wal` is 0 bytes, and deleted journal text disappears from `habits.db`
 * raw bytes (04 §7, §10, 04c §3, stage-a.md §3 A6).
 */
public class WipeTest {

    /** SY-01. Corrupt metadata cannot authorize deleting the phone's records. */
    @Test
    public fun `opening rejects unknown or contradictory wipe markers and unknown modes without deleting`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cases = listOf(
            "guest" to "unknown",
            "guest" to WipeReason.START_WITHOUT_ACCOUNT.wire,
            null to WipeReason.DELETE_GUEST_DATA.wire,
            "unknown" to null,
        )
        for ((mode, marker) in cases) {
            TempHabitsDb.create(dispatcher).use { temp ->
                val seed = openStore(temp.db, dispatcher)
                val habit = seed.addTestHabit("Keep")
                seed.applyTurn {
                    meta.set(MetaKey.MODE, mode)
                    meta.set(MetaKey.WIPE_PENDING, marker)
                }
                seed.close()
                temp.db.close()
                val store = HabitStore(
                    db = temp.db,
                    clock = testClock(),
                    writer = dispatcher,
                    figureBudgetBytes = DEFAULT_TEST_BUDGET_BYTES,
                    backupFiles = testBackupFiles(dispatcher),
                    server = noServer(dispatcher),
                )
                try {
                    store.open()
                    val state = store.state.first { it !is StoreState.Opening }
                    assertEquals(listOf(habit), temp.db.readOnReader { habits().items })
                    assertEquals(StoreState.CannotOpen(OpenProblem.Corrupt), state)
                } finally {
                    store.close()
                }
            }
        }
    }

    @Test
    public fun `wipe removes all data and sensitive bytes while keeping device settings`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)
        val secretMarker = "PRIVATE_JOURNAL_MARKER_9876543210_XYZZY"

        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(today))
            try {
                store.startGuest()
                seedAllTablesAndMeta(store, today, secretMarker)
                val epochBefore = store.epoch

                val result = store.wipe(WipeReason.DELETE_GUEST_DATA)
                assertEquals(WriteResult.Saved(Unit), result)
                assertTrue(store.epoch > epochBefore)

                assertWipedSnapshotAndSettings(store.requireSnapshot())
                assertNull(store.dayNote(today))
                assertTrue(!temp.walFile.exists() || temp.walFile.length() == 0L)

                val rawBytes = temp.file.readBytes().toString(StandardCharsets.ISO_8859_1)
                assertFalse(rawBytes.contains(secretMarker), "Deleted journal marker must not remain in habits.db")
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `wipe stopped at every step finishes cleanly on reopen`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)
        val marker = "CRASH_MARKER_WIPE_TEST_0042"

        val stopHooks = listOf(
            "afterWipePending" to StoreStepHooks(afterWipePending = { error(SIMULATED_WIPE_STOP) }),
            "afterWipeDelete" to StoreStepHooks(afterWipeDelete = { error(SIMULATED_WIPE_STOP) }),
            "afterWipeVacuum" to StoreStepHooks(afterWipeVacuum = { error(SIMULATED_WIPE_STOP) }),
        )

        for ((label, hooks) in stopHooks) {
            TempHabitsDb.create(io = dispatcher).use { temp ->
                val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(today), stepHooks = hooks)
                store.startGuest()
                seedAllTablesAndMeta(store, today, marker)

                val thrown = assertFailsWith<IllegalStateException>(label) {
                    store.wipe(WipeReason.DELETE_GUEST_DATA)
                }
                assertEquals(SIMULATED_WIPE_STOP, thrown.message)
                store.close()

                val reopenedDb = temp.reopen(ioDispatcher = dispatcher)
                val reopenedStore = openStore(db = reopenedDb, writer = dispatcher, clock = testClock(today))
                try {
                    assertWipedSnapshotAndSettings(reopenedStore.requireSnapshot())
                    assertTrue(!temp.walFile.exists() || temp.walFile.length() == 0L, "$label: WAL should be 0 bytes")
                    val rawBytes = temp.file.readBytes().toString(StandardCharsets.ISO_8859_1)
                    assertFalse(rawBytes.contains(marker), "$label: marker must not survive reopen")
                } finally {
                    reopenedStore.close()
                    reopenedDb.close()
                }
            }
        }
    }

    @Test
    public fun `wipe refuses wrong mode reason`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher)
            try {
                assertFailsWith<IllegalStateException> {
                    store.wipe(WipeReason.DELETE_GUEST_DATA)
                }
                store.startGuest()
                assertFailsWith<IllegalStateException> {
                    store.wipe(WipeReason.START_WITHOUT_ACCOUNT)
                }
            } finally {
                store.close()
            }
        }
    }

    private suspend fun seedAllTablesAndMeta(store: HabitStore, today: LocalDate, secretMarker: String) {
        val h = store.addTestHabit("Read", startDate = today)
        store.logEntry(h.id, today, 100, note = "entry note")
        store.setDayNote(today, "day note")
        store.applyTurn {
            routines.put(Routine(RoutineId("r1"), "Morning", ColorKey.ORANGE, updatedAt = 1L), dirty = true)
            groups.put(Group(GroupId("g1"), "Health", updatedAt = 1L), dirty = true)
            journals.put(Journal(JournalId("j2"), "Work", PaletteColor.BLUE, updatedAt = 1L), dirty = true)
            journalPrompts.put(JournalPrompt(PromptId("p1"), "Prompt", updatedAt = 1L), dirty = true)
            journalEntries.put(
                JournalEntry(
                    id = JournalEntryId("je1"),
                    journalId = JournalId("j2"),
                    day = today,
                    entryAt = Instant.ofEpochMilli(5000L),
                    body = secretMarker,
                    updatedAt = 1L,
                ),
                dirty = true,
            )
            meta.set(MetaKey.THEME, ThemeId.BLACK.wire)
            meta.set(MetaKey.HP_ACCENT, AccentId.GREEN.wire)
            meta.set(MetaKey.CELEBRATIONS, META_OFF)
            meta.set(MetaKey.REDUCE_MOTION, META_ON)
            meta.set(MetaKey.HAPTICS, META_OFF)
            meta.set(MetaKey.SERVER_URL, "https://example.test")
            meta.set(MetaKey.TODAY_COMPLETED_FOLDED, META_ON)
            meta.set(MetaKey.TODAY_FOLDED_GROUPS, "[\"g1\"]")
            meta.set(MetaKey.TILES_FOLDED_GROUPS, "[\"g1\"]")
            meta.set(MetaKey.APP_LOCK, META_ON)
            meta.set(MetaKey.LAST_JOURNAL_ID, "j2")
        }
    }

    private fun assertWipedSnapshotAndSettings(snap: Snapshot) {
        assertTrue(snap.habits.isEmpty())
        assertTrue(snap.routines.isEmpty())
        assertTrue(snap.groups.isEmpty())
        assertTrue(snap.journals.isEmpty())
        assertTrue(snap.prompts.isEmpty())
        assertTrue(snap.logs.isEmpty())

        assertEquals(Mode.SIGNED_OUT, snap.meta.mode)
        assertFalse(snap.meta.appLockEnabled)
        assertNull(snap.meta.lastJournalId)

        assertEquals(ThemeId.BLACK, snap.meta.appearance.theme)
        assertEquals(AccentId.GREEN, snap.meta.appearance.accent)
        assertFalse(snap.meta.appearance.celebrations)
        assertTrue(snap.meta.appearance.reduceMotion)
        assertFalse(snap.meta.appearance.haptics)
        assertEquals("https://example.test", snap.meta.server)
        assertTrue(snap.meta.welcomeSeen)
        assertTrue(snap.meta.todayCompletedFolded)
        assertEquals(setOf(GroupId("g1")), snap.meta.todayFoldedGroups)
        assertEquals(setOf(GroupId("g1")), snap.meta.tilesFoldedGroups)
    }
}
