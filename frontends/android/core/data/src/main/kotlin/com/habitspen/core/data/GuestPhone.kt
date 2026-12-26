package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.SnapshotReads
import com.habitspen.core.database.dayNoteCount
import com.habitspen.core.database.journalEntriesPerDay
import com.habitspen.core.database.loggedDayCount
import com.habitspen.core.domain.limits.MAX_SCHEDULE_SEGMENTS
import com.habitspen.core.domain.scoring.shortenSchedule

/** What a guest's phone holds, for *"Bring this phone's data?"* and the room check. */
internal data class GuestPhone(
    val pendingEmail: String?,
    val pendingServer: String? = null,
    val habits: Int,
    val activeHabits: Int,
    val routines: Int,
    val groupNames: List<String>,
    /** Besides the main one, which joins the account's. */
    val journals: Int,
    val prompts: Int,
    val entriesPerDay: Map<String, Int>,
    val dayNotes: Int,
    val logs: Int,
    /** A habit whose days changed too many times to be sent. */
    val tooLongHabit: String?,
) {
    val journalEntries: Int = entriesPerDay.values.sum()

    /** Nothing worth asking about; an empty main journal doesn't count. */
    val isEmpty: Boolean =
        habits + routines + groupNames.size + journals + journalEntries + prompts + dayNotes == 0

    /** "12 habits, 3 routines and 40 journal entries". */
    val summary: String
        get() {
            val parts = listOfNotNull(
                counted(count = habits, one = "habit", many = "habits"),
                counted(count = routines, one = "routine", many = "routines"),
                counted(count = groupNames.size, one = "group", many = "groups"),
                counted(count = journalEntries, one = "journal entry", many = "journal entries"),
                counted(count = journals, one = "other journal", many = "other journals"),
                counted(count = prompts, one = "reflection prompt", many = "reflection prompts"),
                counted(count = dayNotes, one = "day note", many = "day notes"),
            )
            return if (parts.isEmpty()) "nothing yet" else inWords(parts)
        }

    private fun counted(count: Int, one: String, many: String): String? = when (count) {
        0 -> null
        1 -> "1 $one"
        else -> "$count $many"
    }
}

/** Null when the phone isn't a guest's. */
internal fun SnapshotReads.guestPhone(): GuestPhone? {
    if (meta(MetaKey.MODE) != MODE_GUEST) return null
    val habits = habits().items
    return GuestPhone(
        pendingEmail = meta(MetaKey.GUEST_PENDING_EMAIL),
        pendingServer = meta(MetaKey.SERVER_URL),
        habits = habits.size,
        activeHabits = habits.count { it.archivedOn == null },
        routines = routines().size,
        groupNames = groups().map { it.name },
        journals = journals().count { !it.isMain },
        prompts = prompts().size,
        entriesPerDay = journalEntriesPerDay(),
        dayNotes = dayNoteCount(),
        logs = loggedDayCount(),
        tooLongHabit = habits.firstOrNull {
            it.schedule.size > MAX_SCHEDULE_SEGMENTS && shortenSchedule(it.schedule, it.startDate) == null
        }?.name,
    )
}
