package com.habitspen.core.syncprotocol

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One row of a synced table, as it goes over the wire. */
public sealed interface WireRow {
    /** When it was last changed, in UTC milliseconds: the newer change wins. */
    public val updatedAt: Long

    /** True for a deletion. */
    public val deleted: Boolean

    /** Sent only: the server has had this row before, so if it is gone there, it was deleted. */
    public val known: Boolean
}

/** A Routine (`categories`). */
// Reason: EncodeDefault is the only way to leave `known` out when it is false.
@OptIn(ExperimentalSerializationApi::class)
@Serializable
public data class CategoryWire(
    /** Its ID. */
    val id: String,
    /** Its name. */
    val name: String,
    /** Colour key. */
    val color: String = "gray",
    /** Place in the list. */
    val position: Int = 0,
    /** Start, `HH:MM`. */
    @SerialName("start_time") val startTime: String? = null,
    /** End, `HH:MM`. */
    @SerialName("end_time") val endTime: String? = null,
    /** Icon key, empty for the automatic one. */
    val icon: String = "",
    /** Days it rings on. */
    val weekdays: Int = 127,
    /** Sound key. */
    val sound: String = "chime",
    /** Vibration key. */
    val vibration: String = "pulse",
    @SerialName("updated_at") override val updatedAt: Long,
    override val deleted: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val known: Boolean = false,
) : WireRow

/** A Group (`groups`). */
// Reason: EncodeDefault is the only way to leave `known` out when it is false.
@OptIn(ExperimentalSerializationApi::class)
@Serializable
public data class GroupWire(
    /** Its ID. */
    val id: String,
    /** Its name. */
    val name: String = "",
    /** Place in the list. */
    val position: Int = 0,
    @SerialName("updated_at") override val updatedAt: Long,
    override val deleted: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val known: Boolean = false,
) : WireRow

/** One part of a habit's schedule. */
@Serializable
public data class SegmentWire(
    /** First day it holds, `YYYY-MM-DD`. */
    val start: String,
    /** The days it is due on. */
    val weekdays: Int,
)

/** A habit (`habits`). */
// Reason: EncodeDefault is the only way to leave `known` out when it is false.
@OptIn(ExperimentalSerializationApi::class)
@Serializable
public data class HabitWire(
    /** Its ID. */
    val id: String,
    /** The first of [categoryIds], for older apps. */
    @SerialName("category_id") val categoryId: String? = null,
    /** Its Routines, in order. */
    @SerialName("category_ids") val categoryIds: List<String> = emptyList(),
    /** Its Group. */
    @SerialName("group_id") val groupId: String? = null,
    /** Its name. */
    val name: String,
    /** Its description. */
    val description: String = "",
    /** `check`, `percent` or `avoid`. */
    val kind: String,
    /** Importance, 1 to 3. */
    val weight: Int = 2,
    /** When it is due. */
    val schedule: List<SegmentWire>,
    /** Reminder, `HH:MM`. */
    @SerialName("reminder_time") val reminderTime: String? = null,
    /** Colour key. */
    val color: String = "blue",
    /** Icon key, empty for the automatic one. */
    val icon: String = "",
    /** `compact` or `wide`. */
    @SerialName("tile_size") val tileSize: String = "compact",
    /** Place in the list. */
    val position: Int = 0,
    /** First day, `YYYY-MM-DD`. */
    @SerialName("start_date") val startDate: String,
    /** First day it is no longer due. */
    @SerialName("archived_on") val archivedOn: String? = null,
    @SerialName("updated_at") override val updatedAt: Long,
    override val deleted: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val known: Boolean = false,
) : WireRow

/** What was logged for a habit on a day (`entries`). */
// Reason: EncodeDefault is the only way to leave `known` out when it is false.
@OptIn(ExperimentalSerializationApi::class)
@Serializable
public data class EntryWire(
    /** The habit. */
    @SerialName("habit_id") val habitId: String,
    /** The day, `YYYY-MM-DD`. */
    val day: String,
    /** 0 to 100. */
    val value: Int,
    /** Its note. */
    val note: String = "",
    @SerialName("updated_at") override val updatedAt: Long,
    override val deleted: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val known: Boolean = false,
) : WireRow

/** The note of a day (`day_notes`). */
// Reason: EncodeDefault is the only way to leave `known` out when it is false.
@OptIn(ExperimentalSerializationApi::class)
@Serializable
public data class DayNoteWire(
    /** The day, `YYYY-MM-DD`. */
    val day: String,
    /** The note. */
    val note: String = "",
    @SerialName("updated_at") override val updatedAt: Long,
    override val deleted: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val known: Boolean = false,
) : WireRow
