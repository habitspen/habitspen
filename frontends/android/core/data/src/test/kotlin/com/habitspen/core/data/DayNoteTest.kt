package com.habitspen.core.data

import com.habitspen.core.model.DayNote
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies day-note storage, trimming, empty-note deletion, and no-op behavior on absent notes
 * (stage-a.md §2.4, §3 A6, §4). Parity: SY-07.
 */
public class DayNoteTest {

    @Test
    public fun `setDayNote trims, reads back on reader, ignores empty when absent, and deletes when cleared`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val day = LocalDate.of(2026, 6, 30)
            val clock = testClock(day)
            TempHabitsDb.create(io = dispatcher).use { temp ->
                val store = openStore(db = temp.db, writer = dispatcher, clock = clock)
                try {
                    val initialSnap = store.requireSnapshot()
                    assertNull(store.dayNote(day))

                    // Empty or whitespace-only when nothing stored writes and publishes nothing.
                    val noOp = store.setDayNote(day, "   \n\t  ")
                    assertEquals(WriteResult.Saved(null), noOp)
                    assertSame(initialSnap, store.requireSnapshot())

                    // Saving trims whitespace and advances notesRevision.
                    val savedResult = store.setDayNote(day, "  Good day  ")
                    val saved = assertIs<WriteResult.Saved<DayNote?>>(savedResult).value
                    assertEquals("Good day", saved?.note)
                    assertEquals("Good day", store.dayNote(day)?.note)
                    val snapAfterSave = store.requireSnapshot()
                    assertEquals(initialSnap.notesRevision + 1L, snapAfterSave.notesRevision)

                    // Clearing writes a deletion marker and returns null.
                    val cleared = store.setDayNote(day, "   ")
                    assertEquals(WriteResult.Saved(null), cleared)
                    assertNull(store.dayNote(day))
                    assertTrue(store.requireSnapshot().notesRevision > snapAfterSave.notesRevision)

                    // Clearing again when already deleted is a no-op.
                    val snapAfterDelete = store.requireSnapshot()
                    assertEquals(WriteResult.Saved(null), store.setDayNote(day, ""))
                    assertSame(snapAfterDelete, store.requireSnapshot())
                } finally {
                    store.close()
                }
            }
        }
}
