package com.habitspen.core.data

import com.habitspen.core.importer.BackupMoment
import com.habitspen.core.importer.BackupTable
import com.habitspen.core.importer.BackupWriter
import com.habitspen.core.model.BackupRecord
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Order
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.minutes

private const val EXPORTED_AT = "2026-12-24T09:30:00+00:00"
private const val CHANGED = 1_790_000_000_000L
private const val JOURNAL_ENTRIES = 50_000
private const val ENTRIES_A_DAY = 128
private const val LONGEST_BODY = 50_000
private const val LONG_BODY_EVERY = 5_000
private const val ROUTINES_EACH = 128
private const val LONG_SCHEDULE = 200
private const val SHORTER_SCHEDULE = 60
private const val ACTIVE_HABITS = 512
private const val ARCHIVED_AFTER_DAYS = 400L

private val FIRST_DAY: LocalDate = LocalDate.of(2025, 1, 1)

private data class Size(val habits: Int, val routines: Int, val logs: Int, val overLimits: Boolean)

private fun id(kind: Int, number: Int): String =
    "00000000-0000-4000-8000-${kind}${number.toString().padStart(length = 11, padChar = '0')}"

/**
 * A full phone, and one over the limits, comes back whole (04b §6, choice C5). The module's tests
 * run with a 64 MB heap, so a restore that keeps the file in memory fails here.
 * It runs before all others, so that nothing they left behind is counted.
 */
@Order(1)
public class MaximumBackupTest {

    @Test
    public fun `everything a phone may hold is restored and saved again`() {
        roundTrip(Size(habits = 1_024, routines = 128, logs = 365_000, overLimits = false))
    }

    @Test
    public fun `more than the limits is restored too and says so`() {
        roundTrip(Size(habits = 1_100, routines = 130, logs = 400_000, overLimits = true))
    }

    private fun roundTrip(size: Size) = runTest(timeout = 10.minutes) {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val folder = Files.createTempDirectory("habitspen-maximum-").toFile()
        try {
            val first = File(folder, "first.json").also { write(it, size) }
            val second = File(folder, "second.json")
            val third = File(folder, "third.json")
            restoreAndSave(dispatcher, from = first, to = second, size = size)
            restoreAndSave(dispatcher, from = second, to = third, size = size)
            // The same records in the order the phone reads them: as long, and then the same.
            assertEquals(first.length(), second.length())
            assertEquals(-1L, Files.mismatch(second.toPath(), third.toPath()))
        } finally {
            folder.deleteRecursively()
        }
    }

    private suspend fun restoreAndSave(
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
        from: File,
        to: File,
        size: Size,
    ) {
        withGuestStore(dispatcher) { store, _ ->
            val picked = store.stage(FileSource(sizeBytes = from.length()) { from.inputStream() })
            assertEquals(
                FileCounts(
                    habits = size.habits,
                    routines = size.routines,
                    groups = 0,
                    entries = size.logs,
                    journals = 2,
                    journalEntries = JOURNAL_ENTRIES,
                ),
                picked.counts,
            )
            assertEquals(size.overLimits, picked.overLimits)
            assertIs<WriteResult.Saved<Unit>>(store.backups.restore(picked))
            assertEquals(size.habits, store.requireSnapshot().habits.size)
            to.outputStream().use { assertIs<FileResult.Written>(store.backups.save(it)) }
        }
    }

    private fun write(file: File, size: Size) {
        file.bufferedWriter().use { out ->
            val moment = BackupMoment.of(
                nowMillis = Instant.parse("2026-12-24T09:30:00Z").toEpochMilli(),
                utcToday = LocalDate.of(2026, 12, 24),
                localToday = LocalDate.of(2026, 12, 24),
            )
            val writer = BackupWriter(out, moment)
            writer.start(EXPORTED_AT)
            for (table in BackupTable.entries) {
                writer.beginTable(table)
                for (row in rows(table, size)) check(writer.add(row)) { "A made record breaks a rule: $row" }
                writer.endTable()
            }
            writer.finish()
        }
    }

    private fun rows(table: BackupTable, size: Size): Sequence<BackupRecord> = when (table) {
        BackupTable.ROUTINES -> routines(size)
        BackupTable.HABITS -> habits(size)
        BackupTable.ENTRIES -> logs(size)
        BackupTable.JOURNALS -> journals()
        BackupTable.JOURNAL_ENTRIES -> journalEntries()
        BackupTable.GROUPS, BackupTable.DAY_NOTES, BackupTable.PROMPTS -> emptySequence()
    }

    private fun routines(size: Size): Sequence<BackupRecord> = (0 until size.routines).asSequence().map {
        BackupRecord.OfRoutine(
            Routine(
                id = RoutineId(id(kind = 1, number = it)),
                name = "Routine $it",
                position = it,
                updatedAt = CHANGED,
            ),
        )
    }

    private fun habits(size: Size): Sequence<BackupRecord> = (0 until size.habits).asSequence().map { number ->
        val parts = when (number) {
            0 -> LONG_SCHEDULE
            1 -> SHORTER_SCHEDULE
            else -> 1
        }
        BackupRecord.OfHabit(
            Habit(
                id = HabitId(id(kind = 3, number = number)),
                name = "Habit $number",
                kind = HabitKind.PERCENT,
                startDate = FIRST_DAY,
                schedule = List(parts) {
                    ScheduleSegment(start = FIRST_DAY.plusDays(it.toLong()), weekdays = WeekdayMask.EVERY_DAY)
                },
                routineIds = List(ROUTINES_EACH) { RoutineId(id(kind = 1, number = (number + it) % size.routines)) },
                position = number,
                archivedOn = if (number < ACTIVE_HABITS) null else FIRST_DAY.plusDays(ARCHIVED_AFTER_DAYS),
                updatedAt = CHANGED,
            ),
        )
    }

    private fun logs(size: Size): Sequence<BackupRecord> = (0 until size.logs).asSequence().map {
        BackupRecord.OfEntry(
            Entry(
                habitId = HabitId(id(kind = 3, number = it % size.habits)),
                day = FIRST_DAY.plusDays((it / size.habits).toLong()),
                value = it % 101,
                note = "note $it",
                updatedAt = CHANGED,
            ),
        )
    }

    private fun journals(): Sequence<BackupRecord> = sequenceOf(
        BackupRecord.OfJournal(Journal(id = JournalId(id(kind = 6, number = 0)), name = "Journal", isMain = true)),
        BackupRecord.OfJournal(Journal(id = JournalId(id(kind = 6, number = 1)), name = "Work", position = 1)),
    ).map { BackupRecord.OfJournal(it.value.copy(updatedAt = CHANGED)) }

    private fun journalEntries(): Sequence<BackupRecord> = (0 until JOURNAL_ENTRIES).asSequence().map {
        val day = FIRST_DAY.plusDays((it / ENTRIES_A_DAY).toLong())
        BackupRecord.OfJournalEntry(
            JournalEntry(
                id = JournalEntryId(id(kind = 8, number = it)),
                journalId = JournalId(id(kind = 6, number = it % 2)),
                day = day,
                entryAt = day.atStartOfDay().toInstant(ZoneOffset.UTC).plusSeconds((it % ENTRIES_A_DAY).toLong()),
                body = if (it % LONG_BODY_EVERY == 0) "a".repeat(LONGEST_BODY) else "Words of entry $it #focus",
                tags = listOf("focus"),
                updatedAt = CHANGED,
            ),
        )
    }
}
