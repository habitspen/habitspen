package com.habitspen.core.database

/**
 * Current local database schema version and initialization helpers (04 §2, §5.1).
 */
public object Schema {
    /** Latest schema `PRAGMA user_version` supported by this build. */
    public const val LATEST_VERSION: Int = 1

    /** Minimum free disk space required before creating or writing (4 MB, 04 §2). */
    public const val MIN_FREE_BYTES: Long = 4L * 1024L * 1024L

    internal fun createFresh(cache: StatementCache) {
        cache.execOneShot { it.prepare(SchemaSql.CREATE_ROUTINES_TABLE) }
        cache.execOneShot { it.prepare(SchemaSql.CREATE_GROUPS_TABLE) }
        cache.execOneShot { it.prepare(SchemaSql.CREATE_HABITS_TABLE) }
        cache.execOneShot { it.prepare(SchemaSql.CREATE_ENTRIES_TABLE) }
        cache.execOneShot { it.prepare(SchemaSql.CREATE_ENTRIES_BY_DAY_INDEX) }
        cache.execOneShot { it.prepare(SchemaSql.CREATE_DAY_NOTES_TABLE) }
        cache.execOneShot { it.prepare(SchemaSql.CREATE_JOURNALS_TABLE) }
        cache.execOneShot { it.prepare(SchemaSql.CREATE_JOURNAL_ENTRIES_TABLE) }
        cache.execOneShot { it.prepare(SchemaSql.CREATE_JOURNAL_ENTRIES_BY_DAY_INDEX) }
        cache.execOneShot { it.prepare(SchemaSql.CREATE_JOURNAL_ENTRIES_BY_HABIT_INDEX) }
        cache.execOneShot { it.prepare(SchemaSql.CREATE_JOURNAL_ENTRIES_BY_JOURNAL_INDEX) }
        cache.execOneShot { it.prepare(SchemaSql.CREATE_JOURNAL_PROMPTS_TABLE) }
        cache.execOneShot { it.prepare(SchemaSql.CREATE_META_TABLE) }
        cache.execOneShot { it.prepare(SchemaSql.SET_USER_VERSION_1) }
    }
}

/**
 * Schema DDL constants for a fresh `habits.db` (04 §3, ADR 0007, HP14).
 */
public object SchemaSql {
    /** Creates the `categories` (Routines) table. */
    public const val CREATE_ROUTINES_TABLE: String =
        "CREATE TABLE categories (" +
            "id TEXT NOT NULL PRIMARY KEY, " +
            "name TEXT NOT NULL, " +
            "color TEXT NOT NULL, " +
            "position INTEGER NOT NULL, " +
            "start_time TEXT, " +
            "end_time TEXT, " +
            "icon TEXT NOT NULL DEFAULT '', " +
            "weekdays INTEGER NOT NULL DEFAULT 127, " +
            "sound TEXT NOT NULL DEFAULT 'chime', " +
            "vibration TEXT NOT NULL DEFAULT 'pulse', " +
            "updated_at INTEGER NOT NULL, " +
            "deleted INTEGER NOT NULL, " +
            "dirty INTEGER NOT NULL, " +
            "known INTEGER NOT NULL DEFAULT 0" +
            ")"

    /** Creates the `groups` table. */
    public const val CREATE_GROUPS_TABLE: String =
        "CREATE TABLE groups (" +
            "id TEXT NOT NULL PRIMARY KEY, " +
            "name TEXT NOT NULL, " +
            "position INTEGER NOT NULL DEFAULT 0, " +
            "updated_at INTEGER NOT NULL, " +
            "deleted INTEGER NOT NULL, " +
            "dirty INTEGER NOT NULL, " +
            "known INTEGER NOT NULL DEFAULT 0" +
            ")"

    /** Creates the `habits` table. */
    public const val CREATE_HABITS_TABLE: String =
        "CREATE TABLE habits (" +
            "id TEXT NOT NULL PRIMARY KEY, " +
            "category_id TEXT, " +
            "category_ids TEXT NOT NULL DEFAULT '[]', " +
            "group_id TEXT, " +
            "name TEXT NOT NULL, " +
            "description TEXT NOT NULL, " +
            "kind TEXT NOT NULL, " +
            "weight INTEGER NOT NULL, " +
            "schedule TEXT NOT NULL, " +
            "reminder_time TEXT, " +
            "color TEXT NOT NULL, " +
            "icon TEXT NOT NULL DEFAULT '', " +
            "tile_size TEXT NOT NULL DEFAULT 'compact', " +
            "position INTEGER NOT NULL, " +
            "start_date TEXT NOT NULL, " +
            "archived_on TEXT, " +
            "updated_at INTEGER NOT NULL, " +
            "deleted INTEGER NOT NULL, " +
            "dirty INTEGER NOT NULL, " +
            "known INTEGER NOT NULL DEFAULT 0" +
            ")"

    /** Creates the `entries` table. */
    public const val CREATE_ENTRIES_TABLE: String =
        "CREATE TABLE entries (" +
            "habit_id TEXT NOT NULL, " +
            "day TEXT NOT NULL, " +
            "value INTEGER NOT NULL, " +
            "note TEXT NOT NULL, " +
            "updated_at INTEGER NOT NULL, " +
            "deleted INTEGER NOT NULL, " +
            "dirty INTEGER NOT NULL, " +
            "known INTEGER NOT NULL DEFAULT 0, " +
            "PRIMARY KEY (habit_id, day)" +
            ")"

    /** Creates the `entries_by_day` index. */
    public const val CREATE_ENTRIES_BY_DAY_INDEX: String =
        "CREATE INDEX entries_by_day ON entries (day)"

    /** Creates the `day_notes` table. */
    public const val CREATE_DAY_NOTES_TABLE: String =
        "CREATE TABLE day_notes (" +
            "day TEXT NOT NULL PRIMARY KEY, " +
            "note TEXT NOT NULL, " +
            "updated_at INTEGER NOT NULL, " +
            "deleted INTEGER NOT NULL, " +
            "dirty INTEGER NOT NULL, " +
            "known INTEGER NOT NULL DEFAULT 0" +
            ")"

    /** Creates the `journals` table. */
    public const val CREATE_JOURNALS_TABLE: String =
        "CREATE TABLE journals (" +
            "id TEXT NOT NULL PRIMARY KEY, " +
            "name TEXT NOT NULL, " +
            "color TEXT NOT NULL DEFAULT 'orange', " +
            "is_main INTEGER NOT NULL DEFAULT 0, " +
            "position INTEGER NOT NULL DEFAULT 0, " +
            "updated_at INTEGER NOT NULL, " +
            "deleted INTEGER NOT NULL, " +
            "dirty INTEGER NOT NULL, " +
            "known INTEGER NOT NULL DEFAULT 0" +
            ")"

    /** Creates the `journal_entries` table. */
    public const val CREATE_JOURNAL_ENTRIES_TABLE: String =
        "CREATE TABLE journal_entries (" +
            "id TEXT NOT NULL PRIMARY KEY, " +
            "journal_id TEXT, " +
            "day TEXT NOT NULL, " +
            "entry_at INTEGER NOT NULL, " +
            "title TEXT NOT NULL DEFAULT '', " +
            "body TEXT NOT NULL, " +
            "mood TEXT, " +
            "tags TEXT NOT NULL DEFAULT '[]', " +
            "habit_id TEXT, " +
            "category_id TEXT, " +
            "prompt_text TEXT NOT NULL DEFAULT '', " +
            "source_label TEXT NOT NULL DEFAULT '', " +
            "updated_at INTEGER NOT NULL, " +
            "deleted INTEGER NOT NULL, " +
            "dirty INTEGER NOT NULL, " +
            "known INTEGER NOT NULL DEFAULT 0" +
            ")"

    /** Creates the `journal_entries_by_day` index. */
    public const val CREATE_JOURNAL_ENTRIES_BY_DAY_INDEX: String =
        "CREATE INDEX journal_entries_by_day ON journal_entries (day, entry_at)"

    /** Creates the `journal_entries_by_habit` index. */
    public const val CREATE_JOURNAL_ENTRIES_BY_HABIT_INDEX: String =
        "CREATE INDEX journal_entries_by_habit ON journal_entries (habit_id)"

    /** Creates the `journal_entries_by_journal` index. */
    public const val CREATE_JOURNAL_ENTRIES_BY_JOURNAL_INDEX: String =
        "CREATE INDEX journal_entries_by_journal ON journal_entries (journal_id, day, entry_at)"

    /** Creates the `journal_prompts` table. */
    public const val CREATE_JOURNAL_PROMPTS_TABLE: String =
        "CREATE TABLE journal_prompts (" +
            "id TEXT NOT NULL PRIMARY KEY, " +
            "text TEXT NOT NULL, " +
            "position INTEGER NOT NULL, " +
            "updated_at INTEGER NOT NULL, " +
            "deleted INTEGER NOT NULL, " +
            "dirty INTEGER NOT NULL, " +
            "known INTEGER NOT NULL DEFAULT 0" +
            ")"

    /** Creates the `meta` table. */
    public const val CREATE_META_TABLE: String =
        "CREATE TABLE meta (" +
            "key TEXT NOT NULL PRIMARY KEY, " +
            "value TEXT NOT NULL" +
            ")"

    /** Stamps a freshly created database at schema version 1. */
    public const val SET_USER_VERSION_1: String = "PRAGMA user_version = 1"
}

/**
 * Connection lifecycle, transaction, pragma, and maintenance SQL constants (04 §2, §7, HP14).
 */
public object ConnectionSql {
    /** Configures 5,000 ms lock wait timeout on each connection. */
    public const val PRAGMA_BUSY_TIMEOUT: String = "PRAGMA busy_timeout = 5000"

    /** Explicitly disables SQLite foreign key enforcement (04 §2). */
    public const val PRAGMA_FOREIGN_KEYS_OFF: String = "PRAGMA foreign_keys = OFF"

    /** Switches the writer connection to Write-Ahead Logging mode. */
    public const val PRAGMA_JOURNAL_MODE_WAL: String = "PRAGMA journal_mode = WAL"

    /** Sets `NORMAL` synchronization on every connection. */
    public const val PRAGMA_SYNCHRONOUS_NORMAL: String = "PRAGMA synchronous = NORMAL"

    /** Reads the database schema version. */
    public const val PRAGMA_USER_VERSION: String = "PRAGMA user_version"

    /** Checks database integrity without modifying the file. */
    public const val PRAGMA_QUICK_CHECK: String = "PRAGMA quick_check(1)"

    /** Truncates the WAL file back into the main database file (writer only). */
    public const val PRAGMA_WAL_CHECKPOINT_TRUNCATE: String = "PRAGMA wal_checkpoint(TRUNCATE)"

    /** Releases SQLite page cache memory under memory pressure (04 §9). */
    public const val PRAGMA_SHRINK_MEMORY: String = "PRAGMA shrink_memory"

    /** Rebuilds the database file to reclaim free pages after a wipe (04 §7). */
    public const val VACUUM: String = "VACUUM"

    /** Starts a writer transaction taking the reserved lock up front. */
    public const val BEGIN_IMMEDIATE: String = "BEGIN IMMEDIATE"

    /** Starts a read-only snapshot transaction. */
    public const val BEGIN_READ: String = "BEGIN"

    /** Commits the current transaction. */
    public const val COMMIT: String = "COMMIT"

    /** Rolls back the current transaction. */
    public const val ROLLBACK: String = "ROLLBACK"

    /** Reads the number of rows modified by the previous DML statement. */
    public const val SELECT_CHANGES: String = "SELECT changes()"

    /** Detects whether any user table already exists in `sqlite_master`. */
    public const val SELECT_FIRST_USER_TABLE: String =
        "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' LIMIT 1"
}
