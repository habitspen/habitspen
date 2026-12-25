package com.habitspen.core.data

import com.habitspen.core.database.EntryRow
import com.habitspen.core.database.GroupRow
import com.habitspen.core.database.HabitRow
import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.MetaKey
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.DayNote
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.JournalPrompt
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.PromptId
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.ThemeId
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val PATCH_TODAY: LocalDate = LocalDate.of(2026, 6, 30)
private val PATCH_START: LocalDate = LocalDate.of(2026, 3, 1)

/**
 * Verifies that incremental snapshot and [Figures] patching always equals a store freshly opened
 * on the same `habits.db` file across ticks, note-only edits, deletions, quiet rounds, and mixed
 * 8-table transactions (04 §8.2, §10, stage-a.md §3 A6). Parity: SH-17, SY-07, H10.
 */
public class PatchingTest {

    @Test
    public fun `seeded random mutations match a freshly opened store at every step`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val rng = Random(7L)
        val clock = testClock(PATCH_TODAY)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = clock)
            try {
                val habits = seedRandomHabitsAndEntries(store, rng)
                repeat(120) { step ->
                    assertMatchesFreshStore(temp.file, dispatcher, clock, store, "step $step (warm)")
                    applyRandomPatchStep(store, habits, rng, step)
                    assertMatchesFreshStore(temp.file, dispatcher, clock, store, "step $step (after)")
                }
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `rows from all eight tables arriving in one turn match a freshly opened store`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(PATCH_TODAY)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = clock)
            try {
                val h = store.addTestHabit("Read", startDate = PATCH_START)
                store.logEntry(h.id, PATCH_TODAY, 100)
                val beforeRev = store.requireSnapshot().revision

                store.applyTurn {
                    routines.put(
                        Routine(RoutineId("r1"), "Morning", ColorKey.ORANGE, position = 0, updatedAt = 10L),
                        dirty = false,
                    )
                    groups.put(Group(GroupId("g1"), "Health", position = 0, updatedAt = 10L), dirty = false)
                    habits.put(
                        h.copy(groupId = GroupId("g1"), routineIds = listOf(RoutineId("r1")), updatedAt = 10L),
                        dirty = false,
                    )
                    entries.put(
                        Entry(h.id, PATCH_TODAY.minusDays(1), 100, note = "synced", updatedAt = 10L),
                        dirty = false,
                    )
                    dayNotes.put(DayNote(PATCH_TODAY, "great day", updatedAt = 10L), dirty = false)
                    journals.put(
                        Journal(JournalId("j1"), "Journal", PaletteColor.ORANGE, isMain = true, updatedAt = 10L),
                        dirty = false,
                    )
                    journalPrompts.put(
                        JournalPrompt(PromptId("p1"), "What went well?", position = 0, updatedAt = 10L),
                        dirty = false,
                    )
                    journalEntries.put(
                        JournalEntry(
                            id = JournalEntryId("je1"),
                            journalId = JournalId("j1"),
                            day = PATCH_TODAY,
                            entryAt = Instant.ofEpochMilli(1000L),
                            body = "Reflection",
                            link = JournalLink.ToHabit(h.id),
                            updatedAt = 10L,
                        ),
                        dirty = false,
                    )
                }

                val snap = store.requireSnapshot()
                assertEquals(beforeRev + 1L, snap.revision)
                assertEquals(1, snap.routines.size)
                assertEquals(1, snap.groups.size)
                assertEquals(1, snap.journals.size)
                assertEquals(1, snap.prompts.size)
                assertTrue(snap.dayView(PATCH_TODAY.minusDays(1)).items.single().hasNote)
                assertMatchesFreshStore(temp.file, dispatcher, clock, store, "all eight tables")
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `note-only change drops only dayView and preserves lists, logs, and stats caches`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(PATCH_TODAY)
        var habitStatsCount = 0
        var streakBuilds = 0
        var scoreRanges = 0
        val hooks = FiguresHooks(
            onHabitStatsComputed = { habitStatsCount++ },
            onStreakTableBuilt = { streakBuilds++ },
            onScoreRangeComputed = { _, _ -> scoreRanges++ },
        )
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = clock, figuresHooks = hooks)
            try {
                val h = store.addTestHabit("Study", kind = HabitKind.PERCENT, startDate = PATCH_START)
                store.logEntry(h.id, PATCH_TODAY, 60, note = "first")
                val before = store.requireSnapshot()
                before.habitStats(PATCH_TODAY)
                before.streaksOn(PATCH_TODAY)
                before.scores(start = PATCH_TODAY.minusDays(6), end = PATCH_TODAY)
                assertTrue(before.dayView(PATCH_TODAY).items.single().hasNote)

                habitStatsCount = 0
                streakBuilds = 0
                scoreRanges = 0

                store.logEntry(h.id, PATCH_TODAY, 60, note = "")
                val after = store.requireSnapshot()

                assertSame(before.habits, after.habits)
                assertSame(before.logs, after.logs)
                assertEquals(before.notesRevision + 1L, after.notesRevision)
                assertFalse(after.dayView(PATCH_TODAY).items.single().hasNote)

                after.habitStats(PATCH_TODAY)
                after.streaksOn(PATCH_TODAY)
                after.scores(start = PATCH_TODAY.minusDays(6), end = PATCH_TODAY)
                assertEquals(0, habitStatsCount)
                assertEquals(0, streakBuilds)
                assertEquals(0, scoreRanges)
                assertMatchesFreshStore(temp.file, dispatcher, clock, store, "note-only change")
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `deleting a habit with entries and linked journal entries and deleting a Group match fresh`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(PATCH_TODAY)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = clock)
            try {
                val h1 = store.addTestHabit("Read", startDate = PATCH_START)
                val h2 = store.addTestHabit("Walk", startDate = PATCH_START)
                val group = Group(GroupId("g-health"), "Health", position = 0, updatedAt = 5L)
                val journal = Journal(
                    JournalId("j-main"),
                    "Journal",
                    PaletteColor.ORANGE,
                    isMain = true,
                    updatedAt = 5L,
                )
                val linkedEntry = JournalEntry(
                    id = JournalEntryId("je-linked"),
                    journalId = journal.id,
                    day = PATCH_TODAY,
                    entryAt = Instant.ofEpochMilli(2000L),
                    body = "Read notes",
                    link = JournalLink.ToHabit(h1.id),
                    updatedAt = 5L,
                )
                store.applyTurn {
                    groups.put(group, dirty = false)
                    journals.put(journal, dirty = false)
                    habits.put(h1.copy(groupId = group.id, updatedAt = 6L), dirty = false)
                    habits.put(h2.copy(groupId = group.id, updatedAt = 6L), dirty = false)
                    journalEntries.put(linkedEntry, dirty = false)
                }
                store.logEntry(h1.id, PATCH_TODAY, 100, note = "done")
                store.logEntry(h1.id, PATCH_TODAY.minusDays(1), 100)
                store.logEntry(h2.id, PATCH_TODAY, 100)

                store.applyTurn {
                    habits.put(HabitRow.deletion(h1.id, h1.kind, h1.startDate, updatedAt = 100L), dirty = true)
                    entries.put(EntryRow.deletion(h1.id, PATCH_TODAY, updatedAt = 100L), dirty = true)
                    entries.put(EntryRow.deletion(h1.id, PATCH_TODAY.minusDays(1), updatedAt = 100L), dirty = true)
                    journalEntries.put(linkedEntry.copy(link = null, updatedAt = 100L), dirty = true)
                }
                assertMatchesFreshStore(temp.file, dispatcher, clock, store, "after habit delete")

                store.applyTurn {
                    groups.put(GroupRow.deletion(group.id, updatedAt = 200L), dirty = true)
                    habits.put(h2.copy(groupId = null, updatedAt = 200L), dirty = true)
                }
                assertTrue(store.requireSnapshot().groups.isEmpty())
                assertMatchesFreshStore(temp.file, dispatcher, clock, store, "after group delete")
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `quiet write and bookkeeping meta write publish nothing while observable meta updates snapshot`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val clock = testClock(PATCH_TODAY)
            TempHabitsDb.create(io = dispatcher).use { temp ->
                val store = openStore(db = temp.db, writer = dispatcher, clock = clock)
                try {
                    val h = store.addTestHabit("Meditate", startDate = PATCH_START)
                    val snap1 = store.requireSnapshot()
                    snap1.habitStats(PATCH_TODAY)

                    store.applyTurn { habits.put(habit = h, dirty = true, known = false) }
                    assertSame(snap1, store.requireSnapshot())

                    store.applyTurn { meta.set(MetaKey.CURSOR, "cursor-42") }
                    assertSame(snap1, store.requireSnapshot())

                    store.applyTurn {
                        meta.set(MetaKey.THEME, ThemeId.DARK.wire)
                        meta.set(MetaKey.HP_ACCENT, AccentId.MAGENTA.wire)
                    }
                    val snap2 = store.requireSnapshot()
                    assertNotSame(snap1, snap2)
                    assertSame(snap1.habits, snap2.habits)
                    assertEquals(ThemeId.DARK, snap2.meta.appearance.theme)
                    assertEquals(AccentId.MAGENTA, snap2.meta.appearance.accent)
                } finally {
                    store.close()
                }
            }
        }

    @Test
    public fun `bulk sync page of more than 64 values reloads changed logs and matches fresh store`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(PATCH_TODAY)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = clock)
            try {
                val h1 = store.addTestHabit("Bulk", startDate = PATCH_START)
                val h2 = store.addTestHabit("Untouched", startDate = PATCH_START)
                store.logEntry(h2.id, PATCH_TODAY, 100)
                val logBefore = store.requireSnapshot().logs[h2.id]

                store.applyTurn {
                    for (offset in 0 until 80) {
                        val day = PATCH_START.plusDays(offset.toLong())
                        val note = if (offset % 10 == 0) "n$offset" else ""
                        entries.put(Entry(h1.id, day, value = 100, note = note, updatedAt = 50L), dirty = false)
                    }
                }
                val snapAfter = store.requireSnapshot()
                assertSame(logBefore, snapAfter.logs[h2.id])
                assertMatchesFreshStore(temp.file, dispatcher, clock, store, "bulk > 64 values")
            } finally {
                store.close()
            }
        }
    }
}

private suspend fun seedRandomHabitsAndEntries(store: HabitStore, rng: Random): List<Habit> {
    val kinds = HabitKind.entries
    val weights = Importance.entries
    val habits = List(6) { i ->
        store.addTestHabit(
            name = "H$i",
            kind = kinds[i % kinds.size],
            importance = weights[i % weights.size],
            weekdays = if (i % 2 == 0) WeekdayMask.EVERY_DAY else WeekdayMask(0x2A),
            startDate = PATCH_START.plusDays(i.toLong() * 5L),
        )
    }
    store.applyTurn {
        for (h in habits) {
            seedHabitDays(h, rng)
        }
    }
    return habits
}

private fun com.habitspen.core.database.WriteTx.seedHabitDays(habit: Habit, rng: Random) {
    var day = PATCH_START
    while (!day.isAfter(PATCH_TODAY)) {
        if (rng.nextDouble() < 0.6) {
            val raw = rng.nextInt(101)
            val value = when {
                habit.kind == HabitKind.PERCENT -> raw
                raw >= 100 -> 100
                else -> 0
            }
            entries.put(Entry(habit.id, day, value, updatedAt = 1L), dirty = false)
        }
        day = day.plusDays(1)
    }
}

private suspend fun applyRandomPatchStep(store: HabitStore, habits: List<Habit>, rng: Random, step: Int) {
    val habit = habits[rng.nextInt(habits.size)]
    val day = PATCH_TODAY.minusDays(rng.nextInt(130).toLong() - 5L)
    val roll = rng.nextInt(20)
    when {
        roll < 10 -> store.logEntry(habit.id, day, rng.nextInt(101))

        roll < 15 -> store.clearEntry(habit.id, day)

        roll == 15 -> store.setDayNote(day, "note $step")

        roll == 16 -> store.applyTurn {
            entries.put(Entry(habit.id, day, 100, note = "sync $step", updatedAt = step.toLong() + 10L), dirty = false)
        }

        roll == 17 -> store.applyTurn {
            val current = reads.habits().items.first { it.id == habit.id }
            this.habits.put(
                current.copy(
                    importance = Importance.entries[rng.nextInt(Importance.entries.size)],
                    updatedAt = current.updatedAt + 1L,
                ),
                dirty = true,
            )
        }

        roll == 18 -> store.applyTurn { markReload() }

        else -> store.applyTurn {
            journalEntries.put(
                JournalEntry(
                    id = JournalEntryId("je-$step"),
                    journalId = null,
                    day = day,
                    entryAt = Instant.ofEpochMilli(1000L + step),
                    body = "entry $step",
                    updatedAt = step.toLong() + 1L,
                ),
                dirty = true,
            )
        }
    }
}

private suspend fun assertMatchesFreshStore(
    dbFile: File,
    dispatcher: CoroutineDispatcher,
    clock: MutableClock,
    patchedStore: HabitStore,
    label: String,
) {
    val patchedSummary = figureSummary(patchedStore.requireSnapshot())
    val freshDb = HabitsDb(file = dbFile, io = dispatcher, freeBytes = { Long.MAX_VALUE })
    val freshStore = openStore(db = freshDb, writer = dispatcher, clock = clock)
    try {
        val freshSummary = figureSummary(freshStore.requireSnapshot())
        assertEquals(freshSummary, patchedSummary, label)
    } finally {
        freshStore.close()
        freshDb.close()
    }
}

private fun figureSummary(snap: Snapshot): String {
    val weekStart = PATCH_TODAY.minusDays(6)
    return listOf(
        snap.habits.map { it.id },
        snap.routines.map { it.id },
        snap.groups.map { it.id },
        snap.habitStats(PATCH_TODAY),
        snap.habitStats(PATCH_TODAY.minusDays(10)),
        snap.streaksOn(PATCH_TODAY),
        snap.streaksOn(PATCH_TODAY.minusDays(3)),
        snap.scores(start = weekStart, end = PATCH_TODAY),
        snap.scores(start = PATCH_TODAY.minusDays(40), end = PATCH_TODAY.minusDays(20)),
        snap.perfectRunBefore(PATCH_TODAY),
        snap.perfectRunBefore(PATCH_TODAY.plusDays(1)),
        snap.earliestDataDay(PATCH_TODAY),
        snap.dayView(PATCH_TODAY),
        snap.dayView(PATCH_TODAY.minusDays(3)),
    ).toString()
}
