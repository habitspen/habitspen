package com.habitspen.core.model

import java.util.UUID

/**
 * Identifier of a [Habit]. Unvalidated at construction so test fixtures can use readable names.
 */
@JvmInline
public value class HabitId(
    /** Wire string identifier. */
    public val value: String,
) {
    /** Factory helpers for [HabitId]. */
    public companion object {
        /** Generates a lowercase version-4 UUID. */
        public fun random(): HabitId = HabitId(randomUuid())
    }
}

/**
 * Identifier of a [Routine] (wire `category_id`).
 */
@JvmInline
public value class RoutineId(
    /** Wire string identifier. */
    public val value: String,
) {
    /** Factory helpers for [RoutineId]. */
    public companion object {
        /** Generates a lowercase version-4 UUID. */
        public fun random(): RoutineId = RoutineId(randomUuid())
    }
}

/**
 * Identifier of a [Group].
 */
@JvmInline
public value class GroupId(
    /** Wire string identifier. */
    public val value: String,
) {
    /** Factory helpers for [GroupId]. */
    public companion object {
        /** Generates a lowercase version-4 UUID. */
        public fun random(): GroupId = GroupId(randomUuid())
    }
}

/**
 * Identifier of a [Journal].
 */
@JvmInline
public value class JournalId(
    /** Wire string identifier. */
    public val value: String,
) {
    /** Factory helpers for [JournalId]. */
    public companion object {
        /** Generates a lowercase version-4 UUID. */
        public fun random(): JournalId = JournalId(randomUuid())
    }
}

/**
 * Identifier of a [JournalEntry].
 */
@JvmInline
public value class JournalEntryId(
    /** Wire string identifier. */
    public val value: String,
) {
    /** Factory helpers for [JournalEntryId]. */
    public companion object {
        /** Generates a lowercase version-4 UUID. */
        public fun random(): JournalEntryId = JournalEntryId(randomUuid())
    }
}

/**
 * Identifier of a custom [JournalPrompt].
 */
@JvmInline
public value class PromptId(
    /** Wire string identifier. */
    public val value: String,
) {
    /** Factory helpers for [PromptId]. */
    public companion object {
        /** Generates a lowercase version-4 UUID. */
        public fun random(): PromptId = PromptId(randomUuid())
    }
}

private fun randomUuid(): String = UUID.randomUUID().toString()
