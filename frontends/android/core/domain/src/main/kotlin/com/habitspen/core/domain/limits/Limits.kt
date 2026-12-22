package com.habitspen.core.domain.limits

/** Maximum live active (non-archived) habits per account or guest (03 §7.1). */
public const val MAX_ACTIVE_HABITS: Int = 512

/** Maximum live habits per account or guest, archived ones included (03 §7.1). */
public const val MAX_HABITS: Int = 1_024

/** Maximum live routines per account or guest (03 §7.1). */
public const val MAX_ROUTINES: Int = 128

/** Maximum live Groups per account or guest (03 §7.1). */
public const val MAX_GROUPS: Int = 128

/** Maximum stored Group rows per account or guest, deletion markers included (03 §7.1). */
public const val MAX_GROUPS_STORED: Int = 384

/** Maximum live journals per account or guest (03 §7.1). */
public const val MAX_JOURNALS: Int = 32

/** Maximum stored journal rows per account or guest, deletion markers included (03 §7.1). */
public const val MAX_JOURNALS_STORED: Int = 100

/** Maximum live journal entries on a single calendar day (03 §7.1). */
public const val MAX_JOURNAL_ENTRIES_PER_DAY: Int = 128

/** Maximum live journal entries in total (03 §7.1). */
public const val MAX_JOURNAL_ENTRIES: Int = 50_000

/** Maximum stored habit-day entries on the server; never blocks ticking on the phone (03 §7.1). */
public const val MAX_LOGGED_HABIT_DAYS: Int = 365_000

/** Maximum live custom journal prompts (03 §7.1). */
public const val MAX_PROMPTS: Int = 100

/** Maximum position index for ordered items (03 §7.1). */
public const val MAX_POSITION: Int = 100_000

/** Maximum tags attached to one journal entry (03 §7.1). */
public const val MAX_TAGS: Int = 10

/** Maximum routines a single habit can belong to (03 §7.1). */
public const val MAX_ROUTINES_PER_HABIT: Int = 128

/** Maximum schedule segments stored on the server per habit (03 §7.1, 03b §2.3). */
public const val MAX_SCHEDULE_SEGMENTS: Int = 60

/** Maximum simultaneously signed-in devices per account (03 §7.1). */
public const val MAX_DEVICES: Int = 16

/** Maximum import request payload size in bytes, 16 MiB (03 §7.1). */
public const val MAX_IMPORT_REQUEST_BYTES: Int = 16_777_216

/** Maximum habit name length in Unicode code points (03 §7.1). */
public const val MAX_HABIT_NAME: Int = 100

/** Maximum habit description length in Unicode code points (03 §7.1). */
public const val MAX_DESCRIPTION: Int = 2_000

/** Maximum routine name length in Unicode code points (03 §7.1). */
public const val MAX_ROUTINE_NAME: Int = 60

/** Maximum journal name length in Unicode code points (03 §7.1). */
public const val MAX_JOURNAL_NAME: Int = 40

/** Maximum journal entry title length in Unicode code points (03 §7.1). */
public const val MAX_ENTRY_TITLE: Int = 120

/** Maximum journal entry body length in Unicode code points (03 §7.1). */
public const val MAX_ENTRY_BODY: Int = 50_000

/** Maximum custom or snapshot journal prompt text length in Unicode code points (03 §7.1). */
public const val MAX_PROMPT_TEXT: Int = 300

/** Maximum habit entry note or day note length in Unicode code points (03 §7.1). */
public const val MAX_NOTE: Int = 5_000

/** Maximum journal entry source label length in Unicode code points (03 §7.1). */
public const val MAX_SOURCE_LABEL: Int = 60

/** Maximum journal tag length in Unicode code points (03 §7.1). */
public const val MAX_TAG_LENGTH: Int = 30
