package com.habitspen.core.database

import androidx.sqlite.SQLiteStatement
import com.habitspen.core.model.Entry
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntry
import java.time.LocalDate

/**
 * SQL constants for what the journal and the Habit page read on demand (`stage-c.md §3.2`, HP14).
 */
public object JournalReadSql {
    /** Every live entry, newest first, as Flutter orders them. */
    public const val SELECT_LIVE_NEWEST_FIRST: String =
        "SELECT id, journal_id, day, entry_at, title, body, mood, tags, habit_id, category_id, " +
            "prompt_text, source_label, updated_at, deleted FROM journal_entries WHERE deleted = 0 " +
            "ORDER BY day DESC, entry_at DESC, id DESC"

    /** The live entries linked to one habit, newest first. */
    public const val SELECT_LIVE_BY_HABIT: String =
        "SELECT id, journal_id, day, entry_at, title, body, mood, tags, habit_id, category_id, " +
            "prompt_text, source_label, updated_at, deleted FROM journal_entries " +
            "WHERE habit_id = ? AND deleted = 0 ORDER BY day DESC, entry_at DESC, id DESC"

    /** How many entries there are. */
    public const val COUNT_LIVE: String = "SELECT COUNT(*) FROM journal_entries WHERE deleted = 0"

    /** How many entries one day has. */
    public const val COUNT_LIVE_ON_DAY: String =
        "SELECT COUNT(*) FROM journal_entries WHERE day = ? AND deleted = 0"

    /** The moods of a stretch of days, without any text. */
    public const val SELECT_MOODS_BETWEEN: String =
        "SELECT id, day, entry_at, mood FROM journal_entries WHERE deleted = 0 AND day >= ? AND day <= ?"

    /** Every stored journal row, deletion markers included. */
    public const val COUNT_STORED_JOURNALS: String = "SELECT COUNT(*) FROM journals"

    /** One habit's entries that carry a note, newest day first. */
    public const val SELECT_NOTES_OF_HABIT: String =
        "SELECT habit_id, day, value, note, updated_at, deleted FROM entries " +
            "WHERE habit_id = ? AND deleted = 0 AND note != '' ORDER BY day DESC"
}

/** One entry's mood and when it was written, without its text. */
public data class JournalMoodRow(
    /** Wire journal entry ID. */
    val id: String,
    /** Wire calendar day. */
    val day: String,
    /** Creation moment in UTC milliseconds. */
    val entryAt: Long,
    /** Wire mood key, or null. */
    val mood: String?,
)

/**
 * The journal's reads on one connection, reached through [SnapshotReads.journal]. An account holds
 * up to 50,000 entries of 50,000 characters each, so [forEachEntry] hands them over one by one.
 */
public class JournalReads internal constructor(private val cache: StatementCache) {

    /** Every live entry, newest first; only the one being looked at is held. */
    public fun forEachEntry(action: (JournalEntry) -> Unit) {
        val sql = JournalReadSql.SELECT_LIVE_NEWEST_FIRST
        cache.use(key = sql, prepare = { it.prepare(JournalReadSql.SELECT_LIVE_NEWEST_FIRST) }) { stmt ->
            while (stmt.step()) {
                journalEntryRowOf(stmt).toJournalEntry()?.let(action)
            }
        }
    }

    /** The live entries linked to [habit], newest first. */
    public fun entriesOf(habit: HabitId): List<JournalEntry> {
        val sql = JournalReadSql.SELECT_LIVE_BY_HABIT
        return cache.use(key = sql, prepare = { it.prepare(JournalReadSql.SELECT_LIVE_BY_HABIT) }) { stmt ->
            stmt.bindText(1, habit.value)
            buildList { while (stmt.step()) journalEntryRowOf(stmt).toJournalEntry()?.let(::add) }
        }
    }

    /** How many live entries there are. */
    public fun entryCount(): Int = cache.use(
        key = JournalReadSql.COUNT_LIVE,
        prepare = { it.prepare(JournalReadSql.COUNT_LIVE) },
    ) { it.firstInt() }

    /** How many live entries [day] has. */
    public fun entryCountOn(day: LocalDate): Int = cache.use(
        key = JournalReadSql.COUNT_LIVE_ON_DAY,
        prepare = { it.prepare(JournalReadSql.COUNT_LIVE_ON_DAY) },
    ) { stmt ->
        stmt.bindText(1, day.toString())
        stmt.firstInt()
    }

    /** The moods written from [first] to [last], both included. */
    public fun moods(first: LocalDate, last: LocalDate): List<JournalMoodRow> {
        val sql = JournalReadSql.SELECT_MOODS_BETWEEN
        return cache.use(key = sql, prepare = { it.prepare(JournalReadSql.SELECT_MOODS_BETWEEN) }) { stmt ->
            stmt.bindText(1, first.toString())
            stmt.bindText(2, last.toString())
            buildList {
                while (stmt.step()) {
                    add(
                        JournalMoodRow(
                            id = stmt.getText(0),
                            day = stmt.getText(1),
                            entryAt = stmt.getLong(2),
                            mood = stmt.getNullableText(MOOD_COLUMN),
                        ),
                    )
                }
            }
        }
    }

    /** Every stored journal row, deleted ones included. */
    public fun storedJournalRows(): Int = cache.use(
        key = JournalReadSql.COUNT_STORED_JOURNALS,
        prepare = { it.prepare(JournalReadSql.COUNT_STORED_JOURNALS) },
    ) { it.firstInt() }

    /** The entries of [habit] that carry a note, newest day first. */
    public fun notesOf(habit: HabitId): List<Entry> {
        val sql = JournalReadSql.SELECT_NOTES_OF_HABIT
        return cache.use(key = sql, prepare = { it.prepare(JournalReadSql.SELECT_NOTES_OF_HABIT) }) { stmt ->
            stmt.bindText(1, habit.value)
            buildList { while (stmt.step()) entryRowOf(stmt).toEntry()?.let(::add) }
        }
    }

    private fun SQLiteStatement.firstInt(): Int = if (step()) getInt(0) else 0

    private companion object {
        const val MOOD_COLUMN = 3
    }
}
