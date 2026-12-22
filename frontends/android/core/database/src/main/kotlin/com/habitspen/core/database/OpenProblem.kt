package com.habitspen.core.database

/**
 * Classified failure when opening or writing `habits.db` (04 §2, §5.3).
 */
public sealed interface OpenProblem {
    /** Available disk space is below the safe minimum (`DB-FULL`). */
    public data object StorageFull : OpenProblem

    /** The database file was saved by a newer app schema version (`DB-NEWER-<found>`). */
    public data class NewerVersion(
        /** Schema `user_version` found in the file or its WAL. */
        val found: Int,
    ) : OpenProblem

    /** The file header, WAL, tables, or integrity check failed (`DB-CORRUPT`). */
    public data object Corrupt : OpenProblem

    /** Any other I/O or WAL configuration failure (`DB-IO`). */
    public data object Io : OpenProblem
}

/**
 * Outcome of opening `habits.db` (04 §5.1).
 */
public sealed interface OpenResult {
    /** Database is open, initialized at [Schema.LATEST_VERSION], and ready for reads and writes. */
    public data object Ready : OpenResult

    /** Database could not be opened; the existing file was left untouched. */
    public data class CannotOpen(
        /** Classified reason why opening failed. */
        val problem: OpenProblem,
    ) : OpenResult
}
