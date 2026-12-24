package com.habitspen.core.data

import com.habitspen.core.database.StageCounts
import com.habitspen.core.domain.limits.MAX_ACTIVE_HABITS
import com.habitspen.core.domain.limits.MAX_GROUPS
import com.habitspen.core.domain.limits.MAX_HABITS
import com.habitspen.core.domain.limits.MAX_JOURNALS
import com.habitspen.core.domain.limits.MAX_JOURNAL_ENTRIES_PER_DAY
import com.habitspen.core.domain.limits.MAX_LOGGED_HABIT_DAYS
import com.habitspen.core.domain.limits.MAX_ROUTINES
import com.habitspen.core.importer.ImportProblem
import com.habitspen.core.model.CountedThing
import com.habitspen.core.model.MissingData
import java.io.FilterOutputStream
import java.io.OutputStream

/** How writing a file ended. */
public sealed interface FileResult {
    /** Everything was handed to the stream; compare with what the document now holds. */
    public data class Written(
        /** How many bytes went out. */
        val bytes: Long,
        /** Their SHA-256, in lower-case hex. */
        val sha256: String,
    ) : FileResult

    /** A stored record can't be written so that it could be read back (choice C33). */
    public data class BrokenRow(
        /** Which one, by the name the person gave it. */
        val where: String,
    ) : FileResult

    /** The stream stopped taking bytes. */
    public data class Failed(
        /** The phone has no room left. */
        val storageFull: Boolean,
    ) : FileResult
}

/** How reading a file into the stage ended. */
public sealed interface StageResult {
    /** The whole file is good; [staged] is what to restore, apply or discard. */
    public data class Ready(
        /** The checked file. */
        val staged: Staged,
    ) : StageResult

    /** The file can't be used; nothing changed. */
    public data class Refused(
        /** Why. */
        val problem: FileProblem,
    ) : StageResult
}

/** A file that was read and checked, waiting for the person's answer. */
public data class Staged(
    /** Tells this pick from an earlier one. */
    val id: Long,
    /** What kind of file it is, as the preview names it. */
    val label: String,
    /** What it holds. */
    val counts: FileCounts,
    /** Rows an import left out. */
    val skippedRows: Int,
    /** It holds more than the app's limits; it still restores (owner's decision K8). */
    val overLimits: Boolean,
)

/** What a file holds. */
public data class FileCounts(
    /** Habits, archived ones included. */
    val habits: Int,
    /** Routines. */
    val routines: Int,
    /** Groups. */
    val groups: Int,
    /** Logged habit-days. */
    val entries: Int,
    /** Journals. */
    val journals: Int,
    /** Journal entries. */
    val journalEntries: Int,
)

/** Why a file was refused; `:feature:settings` turns each into its sentence (04b §7). */
public sealed interface FileProblem {
    /** Not a Habits Pen backup this app can read. */
    public data object NotABackup : FileProblem

    /** The storage app didn't hand the file over. */
    public data object SourceFailed : FileProblem

    /** An imported file that is damaged, not text, or past a ceiling. */
    public data object Unreadable : FileProblem

    /** A `Checkmarks.csv` whose first column isn't `date`. */
    public data object NotCheckmarks : FileProblem

    /** A ZIP without `Checkmarks.csv`. */
    public data object NoCheckmarksInZip : FileProblem

    /** A CSV file that is neither a habits log nor a journal. */
    public data object UnknownColumns : FileProblem

    /** Nothing in the file to import. */
    public data class NoData(
        /** What was looked for. */
        val what: MissingData,
    ) : FileProblem

    /** An imported file holds more than an account may. */
    public data class TooMany(
        /** The most there may be. */
        val max: Int,
        /** Of what. */
        val what: CountedThing,
    ) : FileProblem

    /** The phone has too little free space to open it. */
    public data class NoRoom(
        /** About how much is needed. */
        val neededMb: Int,
    ) : FileProblem
}

internal fun ImportProblem.toFileProblem(): FileProblem = when (this) {
    ImportProblem.Unreadable -> FileProblem.Unreadable
    ImportProblem.NotABackup -> FileProblem.NotABackup
    ImportProblem.SourceFailed -> FileProblem.SourceFailed
    ImportProblem.NotCheckmarks -> FileProblem.NotCheckmarks
    ImportProblem.NoCheckmarksInZip -> FileProblem.NoCheckmarksInZip
    ImportProblem.UnknownColumns -> FileProblem.UnknownColumns
    is ImportProblem.NoData -> FileProblem.NoData(what)
    is ImportProblem.TooMany -> FileProblem.TooMany(max = max, what = what)
}

internal fun StageCounts.toFileCounts(): FileCounts = FileCounts(
    habits = habits,
    routines = routines,
    groups = groups,
    entries = entries,
    journals = journals,
    journalEntries = journalEntries,
)

internal fun StageCounts.isOverLimits(): Boolean = listOf(
    activeHabits to MAX_ACTIVE_HABITS,
    habits to MAX_HABITS,
    routines to MAX_ROUTINES,
    groups to MAX_GROUPS,
    journals to MAX_JOURNALS,
    busiestDay to MAX_JOURNAL_ENTRIES_PER_DAY,
    entries to MAX_LOGGED_HABIT_DAYS,
).any { (held, limit) -> held > limit }

internal class CountingStream(out: OutputStream) : FilterOutputStream(out) {
    var count: Long = 0
        private set

    override fun write(byte: Int) {
        out.write(byte)
        count++
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        out.write(bytes, offset, length)
        count += length
    }
}
