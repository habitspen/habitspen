package com.habitspen.core.model

import java.time.Instant
import java.time.LocalDate

/**
 * A user journal notebook (03 §2.2).
 */
public data class Journal(
    /** Unique journal identifier. */
    val id: JournalId,
    /** Trimmed journal name (1..40 code points). */
    val name: String,
    /** Accent colour from the 9-colour Habits Pen palette. */
    val color: PaletteColor = PaletteColor.ORANGE,
    /** True for the single non-deletable main journal. */
    val isMain: Boolean = false,
    /** Order position (`0..100_000`). */
    val position: Int = 0,
    /** Last-modified timestamp in UTC milliseconds. */
    val updatedAt: Long = 0,
)

/**
 * Link from a [JournalEntry] to either a [Habit] or a [Routine], never both (03 §2.2).
 */
public sealed interface JournalLink {
    /** Link to a [Habit] (wire `habit_id`). */
    public data class ToHabit(
        /** Target habit ID. */
        val habitId: HabitId,
    ) : JournalLink

    /** Link to a [Routine] (wire `category_id`). */
    public data class ToRoutine(
        /** Target routine ID. */
        val routineId: RoutineId,
    ) : JournalLink

    /** Wire parsing for [JournalLink]. */
    public companion object {
        /**
         * Builds a [JournalLink] from wire `habit_id` and `category_id`: returns [ToHabit] if
         * [habitId] is non-empty, else [ToRoutine] if [routineId] is non-empty, else null (03 §2.3).
         */
        public fun fromWire(habitId: String?, routineId: String?): JournalLink? = when {
            !habitId.isNullOrEmpty() -> ToHabit(HabitId(habitId))
            !routineId.isNullOrEmpty() -> ToRoutine(RoutineId(routineId))
            else -> null
        }
    }
}

/**
 * A single reflection entry in a [Journal] (03 §2.2).
 */
public data class JournalEntry(
    /** Unique journal entry identifier. */
    val id: JournalEntryId,
    /** Owning journal ID, or null for legacy rows belonging to the main journal. */
    val journalId: JournalId?,
    /** Calendar day the entry belongs to. */
    val day: LocalDate,
    /** Creation/log moment (wire `entry_at` epoch milliseconds). */
    val entryAt: Instant,
    /** Trimmed body text (1..50,000 code points). */
    val body: String,
    /** Optional trimmed title (up to 120 code points). */
    val title: String = "",
    /** Optional mood selection. */
    val mood: Mood? = null,
    /** Normalized tags (up to 10; see [normalizeTags]). */
    val tags: List<String> = emptyList(),
    /** Optional link to one habit or one routine. */
    val link: JournalLink? = null,
    /** Optional reflection prompt text (trimmed, clamped to 300 code points). */
    val promptText: String = "",
    /** Optional AI source attribution (`"Added via …"`), preserved across edits. */
    val sourceLabel: String = "",
    /** Last-modified timestamp in UTC milliseconds. */
    val updatedAt: Long = 0,
)

/**
 * A user-authored custom reflection prompt (03 §2.2).
 */
public data class JournalPrompt(
    /** Unique custom prompt identifier. */
    val id: PromptId,
    /** Trimmed prompt text (1..300 code points). */
    val text: String,
    /** Order position (`0..100_000`). */
    val position: Int = 0,
    /** Last-modified timestamp in UTC milliseconds. */
    val updatedAt: Long = 0,
)
