package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.ThemeId
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private const val SIMULATED_GUEST_STOP = "Simulated process stop during startGuest"

/**
 * Verifies [HabitStore.startGuest] stopped at each step and reopened never leaves half-state,
 * and opening an existing guest phone restores missing main journal or `welcome_seen`
 * (stage-a.md §2.3, §2.4, §3 A6).
 */
public class StartGuestTest {

    @Test
    public fun `startGuest creates guest mode, welcome_seen, and main journal atomically and is idempotent`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val today = LocalDate.of(2026, 6, 30)
            TempHabitsDb.create(io = dispatcher).use { temp ->
                val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(today))
                try {
                    // Seed pre-existing theme (kept) and a habit (wiped when starting as guest).
                    store.applyTurn { meta.set(MetaKey.THEME, ThemeId.GLASS.wire) }
                    store.addTestHabit("Leftover", startDate = today)

                    val result = store.startGuest()
                    assertEquals(WriteResult.Saved(Unit), result)

                    val snap = store.requireSnapshot()
                    assertEquals(Mode.GUEST, snap.meta.mode)
                    assertTrue(snap.meta.welcomeSeen)
                    assertEquals(ThemeId.GLASS, snap.meta.appearance.theme)
                    assertTrue(snap.habits.isEmpty())
                    val mainJournal = snap.journals.single()
                    assertEquals("Journal", mainJournal.name)
                    assertEquals(PaletteColor.ORANGE, mainJournal.color)
                    assertTrue(mainJournal.isMain)
                    assertEquals(0, mainJournal.position)

                    // Second startGuest call while already guest does nothing and keeps snapshot identity.
                    assertEquals(WriteResult.Saved(Unit), store.startGuest())
                    assertSame(snap, store.requireSnapshot())
                } finally {
                    store.close()
                }
            }
        }

    @Test
    public fun `startGuest stopped at every step never leaves half-state after reopen`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)

        val cases = listOf(
            Triple(
                "beforeStartGuestPending",
                StoreStepHooks(beforeStartGuestPending = { error(SIMULATED_GUEST_STOP) }),
                Mode.SIGNED_OUT,
            ),
            Triple(
                "afterStartGuestPending",
                StoreStepHooks(afterStartGuestPending = { error(SIMULATED_GUEST_STOP) }),
                Mode.SIGNED_OUT,
            ),
            Triple(
                "afterStartGuestCommit",
                StoreStepHooks(afterStartGuestCommit = { error(SIMULATED_GUEST_STOP) }),
                Mode.GUEST,
            ),
            Triple(
                "afterStartGuestVacuum",
                StoreStepHooks(afterStartGuestVacuum = { error(SIMULATED_GUEST_STOP) }),
                Mode.GUEST,
            ),
        )

        for ((label, hooks, expectedMode) in cases) {
            TempHabitsDb.create(io = dispatcher).use { temp ->
                val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(today), stepHooks = hooks)
                store.applyTurn { meta.set(MetaKey.HP_ACCENT, AccentId.BLUE.wire) }
                store.addTestHabit("Old", startDate = today)

                val thrown = assertFailsWith<IllegalStateException>(label) {
                    store.startGuest()
                }
                assertEquals(SIMULATED_GUEST_STOP, thrown.message)
                store.close()

                val reopenedDb = temp.reopen(ioDispatcher = dispatcher)
                val reopenedStore = openStore(db = reopenedDb, writer = dispatcher, clock = testClock(today))
                try {
                    val snap = reopenedStore.requireSnapshot()
                    assertEquals(expectedMode, snap.meta.mode, label)
                    assertEquals(AccentId.BLUE, snap.meta.appearance.accent, label)
                    if (expectedMode == Mode.GUEST) {
                        assertTrue(snap.meta.welcomeSeen, label)
                        assertEquals(1, snap.journals.count { it.isMain }, label)
                        assertTrue(snap.habits.isEmpty(), label)
                        assertTrue(!temp.walFile.exists() || temp.walFile.length() == 0L, "$label WAL truncated")
                    } else if (label == "afterStartGuestPending") {
                        assertTrue(snap.habits.isEmpty(), "$label pending wipe finished")
                        assertTrue(snap.journals.isEmpty(), "$label no half-made journal")
                    }
                } finally {
                    reopenedStore.close()
                    reopenedDb.close()
                }
            }
        }
    }

    @Test
    public fun `opening a guest database without main journal or welcome_seen restores both`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            temp.gate(writer = dispatcher).turn {
                meta.set(MetaKey.MODE, MODE_GUEST)
            }
            val reopenedDb = temp.reopen(ioDispatcher = dispatcher)
            val store = openStore(db = reopenedDb, writer = dispatcher, clock = testClock(today))
            try {
                val snap = store.requireSnapshot()
                assertEquals(Mode.GUEST, snap.meta.mode)
                assertTrue(snap.meta.welcomeSeen)
                val main = snap.journals.single()
                assertEquals("Journal", main.name)
                assertEquals(PaletteColor.ORANGE, main.color)
                assertTrue(main.isMain)
            } finally {
                store.close()
                reopenedDb.close()
            }
        }
    }
}
