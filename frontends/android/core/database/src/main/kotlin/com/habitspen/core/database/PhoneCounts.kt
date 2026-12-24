package com.habitspen.core.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement

/** What the phone holds, as far as the limits of an import count it (03 §7.5). */
public data class PhoneCounts(
    /** Habits that aren't archived. */
    val activeHabits: Int,
    /** Habits. */
    val habits: Int,
    /** Routines. */
    val routines: Int,
    /** Journals. */
    val journals: Int,
    /** Journal rows, deletion markers included. */
    val storedJournals: Int,
    /** Journal entries. */
    val journalEntries: Int,
    /** Custom prompts. */
    val prompts: Int,
    /** Logged habit-days, deletion markers included. */
    val storedEntries: Int,
)

/** Counts what the phone holds. */
public fun SnapshotReads.phoneCounts(): PhoneCounts = PhoneCounts(
    activeHabits = count { it.prepare(MergeSql.COUNT_ACTIVE_HABITS) },
    habits = count { it.prepare(MergeSql.COUNT_HABITS) },
    routines = count { it.prepare(MergeSql.COUNT_ROUTINES) },
    journals = count { it.prepare(MergeSql.COUNT_JOURNALS) },
    storedJournals = count { it.prepare(MergeSql.COUNT_STORED_JOURNALS) },
    journalEntries = count { it.prepare(MergeSql.COUNT_JOURNAL_ENTRIES) },
    prompts = count { it.prepare(MergeSql.COUNT_PROMPTS) },
    storedEntries = count { it.prepare(MergeSql.COUNT_STORED_ENTRIES) },
)

/** The most entries a day of the attached stage would have once added; 0 when it has none. */
public fun SnapshotReads.busiestMergedDay(): Int = count { it.prepare(MergeSql.BUSIEST_MERGED_DAY) }

/** Adds the attached stage's records to the phone's; its main journal joins the phone's. */
public fun WriteTx.mergeFromStage() {
    for (statement in MergeSql.ADD_ALL) execute(statement)
    markReload()
}

private fun SnapshotReads.count(prepare: (SQLiteConnection) -> SQLiteStatement): Int =
    cache.oneShot(prepare) { if (it.step() && !it.isNull(0)) it.getInt(0) else 0 }
