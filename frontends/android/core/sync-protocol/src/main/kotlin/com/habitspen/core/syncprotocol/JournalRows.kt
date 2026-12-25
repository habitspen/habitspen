package com.habitspen.core.syncprotocol

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A journal (`journals`). */
// Reason: EncodeDefault is the only way to leave `known` out when it is false.
@OptIn(ExperimentalSerializationApi::class)
@Serializable
public data class JournalWire(
    /** Its ID. */
    val id: String,
    /** Its name. */
    val name: String = "",
    /** Colour key. */
    val color: String = "orange",
    /** True for the one that can't be deleted. */
    @SerialName("is_main") val isMain: Boolean = false,
    /** Place in the list. */
    val position: Int = 0,
    @SerialName("updated_at") override val updatedAt: Long,
    override val deleted: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val known: Boolean = false,
) : WireRow

/** A person's own prompt (`journal_prompts`). */
// Reason: EncodeDefault is the only way to leave `known` out when it is false.
@OptIn(ExperimentalSerializationApi::class)
@Serializable
public data class PromptWire(
    /** Its ID. */
    val id: String,
    /** Its words. */
    val text: String = "",
    /** Place in the list. */
    val position: Int = 0,
    @SerialName("updated_at") override val updatedAt: Long,
    override val deleted: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val known: Boolean = false,
) : WireRow

/** A journal entry (`journal_entries`). */
// Reason: EncodeDefault is the only way to leave `known` out when it is false.
@OptIn(ExperimentalSerializationApi::class)
@Serializable
public data class JournalEntryWire(
    /** Its ID. */
    val id: String,
    /** The journal it is in. */
    @SerialName("journal_id") val journalId: String? = null,
    /** The day it belongs to, `YYYY-MM-DD`. */
    val day: String,
    /** When it was written, in UTC milliseconds. */
    @SerialName("entry_at") val entryAt: Long,
    /** Its title. */
    val title: String = "",
    /** Its text. */
    val body: String = "",
    /** Mood key. */
    val mood: String? = null,
    /** Its tags. */
    val tags: List<String> = emptyList(),
    /** The habit it is linked to. */
    @SerialName("habit_id") val habitId: String? = null,
    /** The Routine it is linked to. */
    @SerialName("category_id") val categoryId: String? = null,
    /** The prompt it answers. */
    @SerialName("prompt_text") val promptText: String = "",
    /** Where it came from, if not from an app. */
    @SerialName("source_label") val sourceLabel: String = "",
    @SerialName("updated_at") override val updatedAt: Long,
    override val deleted: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val known: Boolean = false,
) : WireRow
