package com.habitspen.core.database

import com.habitspen.core.model.DayNote
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Group
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalPrompt
import com.habitspen.core.model.Routine
import java.time.LocalDate

/**
 * Typed snapshot and point reads against an open `habits.db` connection (04 §4, 04c §4.1).
 */
public class SnapshotReads internal constructor(internal val cache: StatementCache) {
    /** Reads all live routines in display order (`position, name, id`). */
    public fun routines(): List<Routine> = readLiveRoutines(cache)

    /** Reads all live Groups in display order (`position, name, id`). */
    public fun groups(): List<Group> = readLiveGroups(cache)

    /** Reads all live habits (including archived) in Habit order (`position, name, id`). */
    public fun habits(): LoadedRows<Habit> = readLiveHabits(cache)

    /** Counts every stored Group row, deletion markers included. */
    public fun storedGroupRows(): Int = countStoredGroups(cache)

    /** Reads all live journals in display order (`is_main DESC, position, name, id`). */
    public fun journals(): List<Journal> = readLiveJournals(cache)

    /** The journal's on-demand reads: entries are read one at a time and never all held. */
    public val journal: JournalReads get() = JournalReads(cache)

    /** Reads all live custom prompts in display order (`position, text, id`). */
    public fun prompts(): List<JournalPrompt> = readLivePrompts(cache)

    /** Reads all live entry values without notes for building in-memory `HabitLog`s. */
    public fun entryValues(): LoadedRows<EntryValueRow> = readLiveEntryValues(cache)

    /** Reads all live entry values for one habit. */
    public fun entryValuesForHabit(habitId: HabitId): LoadedRows<EntryValueRow> =
        readLiveEntryValuesForHabit(cache, habitId)

    /** Reads the habit IDs that have a non-empty entry note on [day]. */
    public fun habitsWithNoteOn(day: LocalDate): Set<HabitId> = readHabitsWithNoteOnDay(cache, day)

    /** Reads IDs grouped by day for non-empty entry notes, without reading the note text. */
    public fun notedEntries(): Map<LocalDate, Set<HabitId>> = readNotedEntries(cache)

    /** Reads one live entry (including its note), or null if absent or deleted. */
    public fun entry(habitId: HabitId, day: LocalDate): Entry? =
        readEntryRow(cache = cache, habitId = habitId.value, day = day.toString())?.toEntry()

    /** Reads one live day note, or null if absent or deleted. */
    public fun dayNote(day: LocalDate): DayNote? = readDayNoteRow(cache, day.toString())?.toDayNote()

    /** Reads one live journal entry by [id], or null if absent or deleted. */
    public fun journalEntry(id: JournalEntryId): JournalEntry? = readJournalEntryRow(cache, id)?.toJournalEntry()

    /** Reads the value for [key] from `meta`, or null if absent. */
    public fun meta(key: MetaKey): String? = readMetaValue(cache, key.wire)

    /** Reads every stored key-value pair from `meta` (including unknown keys). */
    public fun allMeta(): Map<String, String> = readAllMeta(cache)
}

/**
 * Single-transaction write scope handed out only by [WriteGate] (04c §4.1, ADR 0009).
 *
 * No function on [WriteTx] can suspend; all writes run synchronously on the writer connection
 * inside `BEGIN IMMEDIATE ... COMMIT`.
 */
public class WriteTx internal constructor(
    private val cache: StatementCache,
    private val changes: ChangeSetBuilder,
    private val onStatement: () -> Unit,
) {
    /** Routine (`categories`) table writes. */
    public val routines: RoutineWriter = RoutineWriter(cache, changes, onStatement)

    /** Group (`groups`) table writes. */
    public val groups: GroupWriter = GroupWriter(cache, changes, onStatement)

    /** Habit (`habits`) table writes. */
    public val habits: HabitWriter = HabitWriter(cache, changes, onStatement)

    /** Entry (`entries`) table writes. */
    public val entries: EntryWriter = EntryWriter(cache, changes, onStatement)

    /** Day note (`day_notes`) table writes. */
    public val dayNotes: DayNoteWriter = DayNoteWriter(cache, changes, onStatement)

    /** Journal (`journals`) table writes. */
    public val journals: JournalWriter = JournalWriter(cache, changes, onStatement)

    /** Journal entry (`journal_entries`) table writes. */
    public val journalEntries: JournalEntryWriter = JournalEntryWriter(cache, changes, onStatement)

    /** Custom prompt (`journal_prompts`) table writes. */
    public val journalPrompts: JournalPromptWriter = JournalPromptWriter(cache, changes, onStatement)

    /** `meta` key-value reads and writes. */
    public val meta: MetaWriter = MetaWriter(cache, changes, onStatement)

    /** What a sync does with rows of every table: acknowledge, send again, forget. */
    public val sync: SyncWriter = SyncWriter(cache, changes, onStatement)

    /** The steps of a guest's move into an account. */
    public val guestMove: GuestMoveWriter = GuestMoveWriter(cache, changes, sync, onStatement)

    /** Snapshot reads on the same writer connection inside this transaction. */
    public val reads: SnapshotReads = SnapshotReads(cache)

    /**
     * Deletes all rows from all 9 tables in Flutter's exact order and writes back the
     * [MetaKey.KEPT_ACROSS_WIPE] values inside this transaction (04 §7 step 1).
     */
    public fun wipeKeepingSettings() {
        val kept = LinkedHashMap<MetaKey, String>()
        for (key in MetaKey.KEPT_ACROSS_WIPE) {
            val value = readMetaValue(cache, key.wire)
            if (value != null) {
                kept[key] = value
            }
        }
        onStatement()
        deleteAllTablesInFlutterOrder()
        for ((key, value) in kept) {
            cache.use(key = MetaSql.UPSERT, prepare = { it.prepare(MetaSql.UPSERT) }) { stmt ->
                stmt.bindText(1, key.wire)
                stmt.bindText(2, value)
                stmt.step()
            }
        }
        changes.markReload()
    }

    // One statement of the restore. Not cached: it names the attached stage, which goes again.
    internal fun execute(statement: Prepared) {
        onStatement()
        cache.execOneShot(statement.make)
    }

    internal fun isTrue(statement: Prepared): Boolean = cache.oneShot(statement.make) { it.step() && it.getInt(0) == 1 }

    /** Marks this transaction as requiring a full snapshot reload. */
    public fun markReload() {
        changes.markReload()
    }

    private fun deleteAllTablesInFlutterOrder() {
        cache.exec(RoutineSql.DELETE_ALL) { it.prepare(RoutineSql.DELETE_ALL) }
        cache.exec(GroupSql.DELETE_ALL) { it.prepare(GroupSql.DELETE_ALL) }
        cache.exec(HabitSql.DELETE_ALL) { it.prepare(HabitSql.DELETE_ALL) }
        cache.exec(EntrySql.DELETE_ALL) { it.prepare(EntrySql.DELETE_ALL) }
        cache.exec(DayNoteSql.DELETE_ALL) { it.prepare(DayNoteSql.DELETE_ALL) }
        cache.exec(JournalSql.DELETE_ALL) { it.prepare(JournalSql.DELETE_ALL) }
        cache.exec(JournalPromptSql.DELETE_ALL) { it.prepare(JournalPromptSql.DELETE_ALL) }
        cache.exec(JournalEntrySql.DELETE_ALL) { it.prepare(JournalEntrySql.DELETE_ALL) }
        cache.exec(MetaSql.DELETE_ALL) { it.prepare(MetaSql.DELETE_ALL) }
    }
}
