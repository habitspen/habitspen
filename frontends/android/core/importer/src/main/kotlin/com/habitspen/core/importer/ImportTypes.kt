package com.habitspen.core.importer

import com.habitspen.core.model.BackupRecord
import com.habitspen.core.model.CountedThing
import com.habitspen.core.model.MissingData
import java.time.LocalDate

/** Where an import puts its records: as a backup read does, and over one that is already there. */
public class ImportSink(
    /** Forgets lists and keeps records, refusing a key twice. */
    public val records: BackupSink,
    /** Keeps a record in place of one with the same key; true when the key is new. */
    public val put: (record: BackupRecord) -> Boolean,
) {
    internal fun add(record: BackupRecord): Boolean = records.add(record)
}

/** What an import needs from outside: the time, today, and new IDs. */
public class ImportStamp(
    /** What "past" is measured from. */
    public val moment: BackupMoment,
    /** Today on this phone: where a habit with no logged day starts. */
    public val today: LocalDate,
    /** The change time of every imported record. */
    public val now: Long,
    /** A new random ID. */
    public val newId: () -> String,
)

/** How reading a file to import ended. Nothing is thrown across this border. */
public sealed interface ImportRead {
    /** Every record went into the sink. */
    public data class Complete(
        /** What kind of file it was, as the preview names it. */
        val label: String,
        /** Rows left out for a missing or impossible field. */
        val skippedRows: Int,
        /** The links between records still have to be checked (a Habits Pen JSON file). */
        val needsLinkCheck: Boolean = false,
    ) : ImportRead

    /** The file can't be imported. */
    public data class Refused(
        /** Why. */
        val problem: ImportProblem,
    ) : ImportRead
}

/** Why a file can't be imported; each is one sentence of 04b §5. */
public sealed interface ImportProblem {
    /** Damaged, not text, or past a ceiling. */
    public data object Unreadable : ImportProblem

    /** A JSON file that isn't a Habits Pen backup. */
    public data object NotABackup : ImportProblem

    /** The source stopped giving the file. */
    public data object SourceFailed : ImportProblem

    /** A `Checkmarks.csv` whose first column isn't `date`. */
    public data object NotCheckmarks : ImportProblem

    /** A ZIP without `Checkmarks.csv`. */
    public data object NoCheckmarksInZip : ImportProblem

    /** A CSV file that is neither a habits log nor a journal. */
    public data object UnknownColumns : ImportProblem

    /** Nothing in the file to import. */
    public data class NoData(
        /** What was looked for. */
        val what: MissingData,
    ) : ImportProblem

    /** More than an account may hold. */
    public data class TooMany(
        /** The most there may be. */
        val max: Int,
        /** Of what. */
        val what: CountedThing,
    ) : ImportProblem
}

internal fun refused(problem: ImportProblem): ImportRead = ImportRead.Refused(problem)
