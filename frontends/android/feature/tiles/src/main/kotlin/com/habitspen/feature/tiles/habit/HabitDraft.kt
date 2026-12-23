package com.habitspen.feature.tiles.habit

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.limits.MAX_DESCRIPTION
import com.habitspen.core.domain.limits.MAX_HABIT_NAME
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.Routine
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.codePointLength
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.serialization.Serializable
import java.time.LocalTime

private const val MINUTES_PER_HOUR = 60

private const val NEW_HABIT_ICON = "sun"

/** 8:00 AM, where the editor's reminder starts. */
private const val DEFAULT_REMINDER_MINUTE = 8 * MINUTES_PER_HOUR

/**
 * What the habit editor's fields hold. It is kept in saved state, so a form survives the app being
 * put away.
 */
@Immutable
@Serializable
internal data class HabitDraft(
    val name: String = "",
    val description: String = "",
    val kind: HabitKind = HabitKind.CHECK,
    /** An icon key, or `""` while the app picks one. A new habit starts with the sun, as today. */
    val icon: String = NEW_HABIT_ICON,
    val color: ColorKey = ColorKey.BLUE,
    val weekdays: Int = WeekdayMask.EVERY_DAY.bits,
    val importance: Importance = Importance.MEDIUM,
    val groupId: String? = null,
    /** A Group to make when the habit is saved (G21). */
    val newGroup: String? = null,
    val routineIds: List<String> = emptyList(),
    val reminder: Boolean = false,
    val reminderMinute: Int = DEFAULT_REMINDER_MINUTE,
) {
    val days: WeekdayMask
        get() = WeekdayMask(weekdays)

    val reminderTime: LocalTime?
        get() = if (reminder) {
            LocalTime.of(reminderMinute / MINUTES_PER_HOUR, reminderMinute % MINUTES_PER_HOUR)
        } else {
            null
        }

    /**
     * The same form without Routines and a Group that no longer exist, so a deletion elsewhere
     * neither shows nor makes the editor look edited.
     */
    fun without(routines: List<Routine>, groups: List<Group>): HabitDraft {
        val liveRoutines = routines.mapTo(HashSet()) { it.id.value }
        return copy(
            routineIds = routineIds.filter { it in liveRoutines },
            groupId = groupId?.takeIf { id -> groups.any { it.id == GroupId(id) } },
        )
    }

    /** True when saving this form would change nothing about [original] (`_dirty`). */
    fun matches(original: HabitDraft): Boolean = name.trimWhiteSpace() == original.name.trimWhiteSpace() &&
        description.trimWhiteSpace() == original.description.trimWhiteSpace() &&
        copy(
            name = "",
            description = "",
            routineIds = emptyList(),
            reminderMinute = if (reminder) reminderMinute else 0,
        ) == original.copy(
            name = "",
            description = "",
            routineIds = emptyList(),
            reminderMinute = if (original.reminder) original.reminderMinute else 0,
        ) &&
        routineIds.toSet() == original.routineIds.toSet()

    /** True when the form can be saved as far as its own fields go. */
    fun isValid(): Boolean {
        val trimmed = name.trimWhiteSpace()
        return trimmed.isNotEmpty() &&
            trimmed.codePointLength() <= MAX_HABIT_NAME &&
            description.trimWhiteSpace().codePointLength() <= MAX_DESCRIPTION &&
            days != WeekdayMask.NONE
    }
}

/** The form as it opens for an existing habit. */
internal fun Habit.toDraft(): HabitDraft = HabitDraft(
    name = name,
    description = description,
    kind = kind,
    icon = if (icon.isHabitIcon) icon.wire else IconKey.AUTOMATIC.wire,
    color = ColorKey.fromWire(color.palette.wire),
    weekdays = currentWeekdays.bits,
    importance = importance,
    groupId = groupId?.value,
    routineIds = routineIds.map { it.value },
    reminder = reminderTime != null,
    reminderMinute = reminderTime?.let { it.hour * MINUTES_PER_HOUR + it.minute } ?: DEFAULT_REMINDER_MINUTE,
)
