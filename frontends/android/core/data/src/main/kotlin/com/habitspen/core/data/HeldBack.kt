package com.habitspen.core.data

import com.habitspen.core.database.SyncKey
import com.habitspen.core.database.SyncedTable
import com.habitspen.core.syncprotocol.CategoryWire
import com.habitspen.core.syncprotocol.DayNoteWire
import com.habitspen.core.syncprotocol.EntryWire
import com.habitspen.core.syncprotocol.GroupWire
import com.habitspen.core.syncprotocol.HabitWire
import com.habitspen.core.syncprotocol.JournalEntryWire
import com.habitspen.core.syncprotocol.JournalWire
import com.habitspen.core.syncprotocol.PromptWire
import com.habitspen.core.syncprotocol.WireRow

/**
 * What stays on the phone because the server won't take it: rows a full account has no room for
 * (C17), and habits whose days changed too many times (03b §2.3). Kept in memory only, so the next
 * start of the app tries them again. Used by one sync round at a time.
 */
internal class HeldBack {
    private val noRoom = LinkedHashSet<SyncKey>()
    private val tooLong = LinkedHashMap<String, String>()
    private var isRoomMade = false

    /** True for a row that stays here, itself or because of what it names. */
    fun holds(row: WireRow): Boolean = !row.deleted && (row.key() in noRoom || belongsToHeld(row))

    /** Whether something [row] names is only on this phone: its habit, journal, Routine or Group. */
    fun belongsToHeld(row: WireRow): Boolean = when (row) {
        is HabitWire ->
            row.id in tooLong ||
                holds(SyncedTable.GROUPS, row.groupId) ||
                row.categoryIds.any { holds(SyncedTable.ROUTINES, it) }

        is EntryWire -> holdsHabit(row.habitId)

        is JournalEntryWire -> holdsHabit(row.habitId) ||
            holds(SyncedTable.JOURNALS, row.journalId) ||
            holds(SyncedTable.ROUTINES, row.categoryId)

        is CategoryWire, is DayNoteWire, is GroupWire, is JournalWire, is PromptWire -> false
    }

    fun hold(key: SyncKey) {
        noRoom.add(key)
    }

    /** The server took the row of [key]; a deletion also makes room for others of its table. */
    fun taken(key: SyncKey, deletion: Boolean) {
        noRoom.remove(key)
        if (deletion && noRoom.removeAll { it.table == key.table }) isRoomMade = true
    }

    /** True once after a deletion made room for rows that were held back: they can go up now. */
    fun takeRoomMade(): Boolean = isRoomMade.also { isRoomMade = false }

    /** Habits by ID and name whose days can't be sent. */
    fun setTooLong(habits: Map<String, String>) {
        tooLong.clear()
        tooLong.putAll(habits)
    }

    /** The person asked for a sync: everything is tried again. */
    fun tryAgain() {
        noRoom.clear()
    }

    /** What Data & sync says about it, line by line. */
    fun lines(): List<String> {
        val kinds = KINDS.mapNotNull { kind ->
            val count = noRoom.count { it.table == kind.table }
            if (count == 0) null else "$count " + if (count == 1) kind.one else kind.many
        }
        val room = if (kinds.isEmpty()) {
            emptyList()
        } else {
            val verb = if (noRoom.size == 1) "is" else "are"
            listOf("Your account is full: ${inWords(kinds)} $verb only on this phone.")
        }
        return room + tooLong.values.map { "$it can't sync: its days changed too many times." }
    }

    private fun holdsHabit(id: String?): Boolean = id != null && (id in tooLong || holds(SyncedTable.HABITS, id))

    private fun holds(table: SyncedTable, id: String?): Boolean = id != null && SyncKey(table, id) in noRoom

    private companion object {
        val KINDS = listOf(
            Kind(SyncedTable.HABITS, one = "habit", many = "habits"),
            Kind(SyncedTable.ROUTINES, one = "routine", many = "routines"),
            Kind(SyncedTable.GROUPS, one = "group", many = "groups"),
            Kind(SyncedTable.JOURNALS, one = "journal", many = "journals"),
            Kind(SyncedTable.JOURNAL_ENTRIES, one = "journal entry", many = "journal entries"),
            Kind(SyncedTable.PROMPTS, one = "reflection prompt", many = "reflection prompts"),
            Kind(SyncedTable.ENTRIES, one = "logged day", many = "logged days"),
            Kind(SyncedTable.DAY_NOTES, one = "day note", many = "day notes"),
        )
    }
}

/** What one row, or several, of [table] is called. */
private class Kind(val table: SyncedTable, val one: String, val many: String)

/** "a", "a and b", "a, b and c". */
internal fun inWords(parts: List<String>): String =
    if (parts.size < 2) parts.firstOrNull().orEmpty() else parts.dropLast(1).joinToString() + " and " + parts.last()
