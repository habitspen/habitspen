package com.habitspen.core.importer

import com.habitspen.core.model.RecordKind

/** The first line of the file's top level: what it is (04b §3.1 item 1). */
internal const val BACKUP_FORMAT = "habits-pen-backup"

/** The newest file version this app reads, and the one it writes. */
internal const val BACKUP_VERSION = 2

/** The names of the file's parts and of every row's fields, as Flutter's `toJson` writes them. */
internal object BackupFields {
    const val FORMAT = "format"
    const val VERSION = "version"
    const val EXPORTED_AT = "exported_at"
    const val USER = "user"
    const val DEVICES = "devices"
    const val EMAILED_LINKS = "emailed_links"
    const val ACTIVITY = "activity"
    const val MCP_CONNECTIONS = "mcp_connections"
    const val EMAIL = "email"
    const val DISPLAY_NAME = "display_name"
    const val CREATED_AT = "created_at"
    const val EMAIL_CONFIRMED = "email_confirmed"
    const val NEW_SIGN_IN_EMAILS = "new_sign_in_emails"

    const val ID = "id"
    const val NAME = "name"
    const val COLOR = "color"
    const val POSITION = "position"
    const val START_TIME = "start_time"
    const val END_TIME = "end_time"
    const val ICON = "icon"
    const val WEEKDAYS = "weekdays"
    const val SOUND = "sound"
    const val VIBRATION = "vibration"
    const val UPDATED_AT = "updated_at"
    const val DELETED = "deleted"
    const val ROUTINE_ID = "category_id"
    const val ROUTINE_IDS = "category_ids"
    const val GROUP_ID = "group_id"
    const val DESCRIPTION = "description"
    const val KIND = "kind"
    const val WEIGHT = "weight"
    const val SCHEDULE = "schedule"
    const val START = "start"
    const val REMINDER_TIME = "reminder_time"
    const val TILE_SIZE = "tile_size"
    const val START_DATE = "start_date"
    const val ARCHIVED_ON = "archived_on"
    const val HABIT_ID = "habit_id"
    const val DAY = "day"
    const val VALUE = "value"
    const val NOTE = "note"
    const val IS_MAIN = "is_main"
    const val ENTRY_AT = "entry_at"
    const val TITLE = "title"
    const val BODY = "body"
    const val JOURNAL_ID = "journal_id"
    const val MOOD = "mood"
    const val TAGS = "tags"
    const val PROMPT_TEXT = "prompt_text"
    const val SOURCE_LABEL = "source_label"
    const val TEXT = "text"
}

/** The eight lists of records in the file, in the order they are written. */
public enum class BackupTable(
    /** What its rows are. */
    public val kind: RecordKind,
    /** The list's name in the file. */
    public val key: String,
    /** The most rows a restore reads (04b §3.2). */
    public val maxRows: Int,
) {
    /** Routines; `categories` on the wire. */
    ROUTINES(kind = RecordKind.ROUTINE, key = "categories", maxRows = 1_280),

    /** Groups. */
    GROUPS(kind = RecordKind.GROUP, key = "groups", maxRows = 1_280),

    /** Habits. */
    HABITS(kind = RecordKind.HABIT, key = "habits", maxRows = 10_240),

    /** Logged habit-days. */
    ENTRIES(kind = RecordKind.ENTRY, key = "entries", maxRows = 3_650_000),

    /** Day notes. */
    DAY_NOTES(kind = RecordKind.DAY_NOTE, key = "day_notes", maxRows = 36_890),

    /** Journals. */
    JOURNALS(kind = RecordKind.JOURNAL, key = "journals", maxRows = 320),

    /** Journal entries. */
    JOURNAL_ENTRIES(kind = RecordKind.JOURNAL_ENTRY, key = "journal_entries", maxRows = 500_000),

    /** Custom journal prompts. */
    PROMPTS(kind = RecordKind.PROMPT, key = "journal_prompts", maxRows = 1_000),
}
