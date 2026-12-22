package com.habitspen.core.database

/**
 * Read-only observations gathered from disk before opening `habits.db` for writing (04 §5.1).
 */
public data class FileInspection(
    /** Whether `habits.db` exists on disk. */
    val fileExists: Boolean,
    /** Byte length of `habits.db` (`0` when absent). */
    val fileLength: Long,
    /** Whether `habits.db-wal` exists and has non-zero bytes. */
    val walHasContent: Boolean,
    /** `PRAGMA user_version` read from a read-only connection (`0` when absent or empty). */
    val userVersion: Int = 0,
    /** Whether any non-internal SQLite table exists in `sqlite_master`. */
    val hasTables: Boolean = false,
)

/**
 * Action chosen from a [FileInspection] before opening the writer connection (04 §5.1).
 */
public sealed interface OpenDecision {
    /** Initialize a brand-new schema at [Schema.LATEST_VERSION]. */
    public data object CreateFresh : OpenDecision

    /** Open the existing database at [Schema.LATEST_VERSION] without modifying its schema. */
    public data object OpenExisting : OpenDecision

    /** Run incremental schema steps from [fromVersion] up to [toVersion]. */
    public data class Migrate(
        /** Existing `user_version` found in the database. */
        val fromVersion: Int,
        /** Target schema version to migrate to. */
        val toVersion: Int,
    ) : OpenDecision

    /** Leave the file untouched and report [problem]. */
    public data class Refuse(
        /** Classified reason the file was refused. */
        val problem: OpenProblem,
    ) : OpenDecision
}

/**
 * Decides how [HabitsDb] should open `habits.db` from a read-only [inspection] (04 §5.1).
 */
public fun decideOpen(inspection: FileInspection, latestVersion: Int = Schema.LATEST_VERSION): OpenDecision {
    val emptyOrMissing = !inspection.fileExists || inspection.fileLength == 0L
    return when {
        emptyOrMissing && inspection.walHasContent -> OpenDecision.Refuse(OpenProblem.Corrupt)

        emptyOrMissing -> OpenDecision.CreateFresh

        inspection.userVersion == 0 && !inspection.hasTables -> OpenDecision.CreateFresh

        inspection.userVersion == 0 -> OpenDecision.Refuse(OpenProblem.Corrupt)

        inspection.userVersion == latestVersion -> OpenDecision.OpenExisting

        inspection.userVersion in 1 until latestVersion -> OpenDecision.Migrate(
            fromVersion = inspection.userVersion,
            toVersion = latestVersion,
        )

        else -> OpenDecision.Refuse(OpenProblem.NewerVersion(found = inspection.userVersion))
    }
}
