package com.habitspen.core.testing

import com.habitspen.core.syncprotocol.CategoryWire
import com.habitspen.core.syncprotocol.DatabaseWire
import com.habitspen.core.syncprotocol.DayNoteWire
import com.habitspen.core.syncprotocol.EntryWire
import com.habitspen.core.syncprotocol.GroupWire
import com.habitspen.core.syncprotocol.HabitWire
import com.habitspen.core.syncprotocol.JournalEntryWire
import com.habitspen.core.syncprotocol.JournalWire
import com.habitspen.core.syncprotocol.PromptWire
import com.habitspen.core.syncprotocol.RejectionWire
import com.habitspen.core.syncprotocol.SyncReply
import com.habitspen.core.syncprotocol.SyncRequest
import com.habitspen.core.syncprotocol.SyncRows
import com.habitspen.core.syncprotocol.SyncTable
import com.habitspen.core.syncprotocol.WireJson
import com.habitspen.core.syncprotocol.WireRow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** `POST /sync` as `backend/app/routers/sync.py` answers it. */
internal class FakeSync(private val server: FakeServer) {

    private class No(val reason: String, val message: String)

    fun answer(account: FakeAccount, request: SyncRequest): SyncReply {
        val database = DatabaseWire(id = server.databaseId, afterRestore = server.afterRestore)
        if (request.cursor in 1 until account.purgedRev) {
            return SyncReply(cursor = 0, database = database, restart = "purged")
        }
        val sentBack = LinkedHashMap<RowKey, WireRow>()
        val rejected = ArrayList<RejectionWire>()
        for (table in SyncTable.entries) {
            request.changes.rows(table).forEachIndexed { index, row ->
                val no = refusal(account, row)
                if (no == null) {
                    save(account, row, sentBack)
                } else {
                    server.refused(table, no.reason)
                    rejected += RejectionWire(
                        table = table.wire,
                        index = index,
                        reason = no.reason,
                        message = no.message,
                        server = account.rows[keyOf(row)]?.row?.let(::jsonOf),
                    )
                }
            }
        }
        val changed = account.rows.entries.filter { it.value.rev > request.cursor }.sortedBy { it.value.rev }
        val page = changed.take(server.pageRows)
        for ((key, stored) in page) sentBack[key] = stored.row
        return SyncReply(
            cursor = if (page.size < changed.size) page.last().value.rev else account.rev,
            more = page.size < changed.size,
            database = database,
            changes = syncRowsOf(sentBack.values),
            rejected = rejected,
        )
    }

    private fun refusal(account: FakeAccount, row: WireRow): No? {
        val key = keyOf(row)
        val here = account.rows[key]
        val asked = server.refuse(row)
        return when {
            asked != null -> No(reason = "invalid", message = asked)

            here == null && row.known -> No(reason = "purged", message = "It was deleted on another device")

            here == null && server.belongsToAnother(account, key) -> No(reason = "not_found", message = "Not found")

            here != null && kindOf(here.row) != kindOf(row) ->
                No(reason = "kind_changed", message = "A habit's kind can't be changed")

            else -> refusalOfShape(account, row, isNew = here?.row?.deleted != false && !row.deleted)
        }
    }

    private fun kindOf(row: WireRow): String? = (row as? HabitWire)?.kind

    private fun refusalOfShape(account: FakeAccount, row: WireRow, isNew: Boolean): No? = when (row) {
        is EntryWire -> No(reason = "unknown_habit", message = "Habit not found")
            .takeIf { RowKey(SyncTable.HABITS, row.habitId) !in account.rows }

        is JournalEntryWire -> No(reason = "journal_deleted", message = "That journal was deleted.")
            .takeIf { !row.deleted && row.journalId != null && !account.alive(SyncTable.JOURNALS, row.journalId) }

        is HabitWire -> No(reason = "quota", message = "You can have up to 1,024 habits.")
            .takeIf { isNew && account.habits.size >= server.maxHabits }

        is JournalWire -> No(reason = "main_journal", message = "Only one main journal is allowed.")
            .takeIf { isNew && row.isMain && account.journals.any(JournalWire::isMain) }

        is CategoryWire, is DayNoteWire, is GroupWire, is PromptWire -> null
    }

    private fun save(account: FakeAccount, sent: WireRow, sentBack: MutableMap<RowKey, WireRow>) {
        val key = keyOf(sent)
        val here = account.rows[key]?.row
        if (here != null && here.updatedAt >= sent.updatedAt) {
            if (here.updatedAt != sent.updatedAt) sentBack[key] = here
            return
        }
        val row = if (sent.deleted) blanked(sent) else linked(account, stored(sent))
        account.put(row)
        server.wrote("${key.table.wire}:${key.key}")
        if (row.deleted) {
            sentBack[key] = row
            deleteWhatHangsOn(account, row)
        }
    }

    private fun deleteWhatHangsOn(account: FakeAccount, row: WireRow) {
        when (row) {
            is HabitWire -> forgetHabit(account, row)

            is JournalWire -> for (entry in account.journalEntries.filter { it.journalId == row.id }) {
                account.put(blanked(entry.copy(deleted = true, updatedAt = entry.updatedAt + 1)))
            }

            is GroupWire -> for (habit in account.habits.filter { it.groupId == row.id }) {
                account.put(habit.copy(groupId = null, updatedAt = habit.updatedAt + 1))
            }

            is CategoryWire, is DayNoteWire, is EntryWire, is JournalEntryWire, is PromptWire -> Unit
        }
    }

    /** Links to what isn't in the account are left out. */
    private fun linked(account: FakeAccount, row: WireRow): WireRow = when (row) {
        is HabitWire -> {
            val routines = row.categoryIds.filter { account.alive(SyncTable.ROUTINES, it) }
            row.copy(
                categoryIds = routines,
                categoryId = routines.firstOrNull(),
                groupId = row.groupId?.takeIf { account.alive(SyncTable.GROUPS, it) },
            )
        }

        is JournalEntryWire -> row.copy(
            habitId = row.habitId?.takeIf { account.alive(SyncTable.HABITS, it) },
            categoryId = row.categoryId?.takeIf { account.alive(SyncTable.ROUTINES, it) },
            journalId = row.journalId ?: account.journals.first { it.isMain }.id,
        )

        is CategoryWire, is DayNoteWire, is EntryWire, is GroupWire, is JournalWire, is PromptWire -> row
    }

    private fun forgetHabit(account: FakeAccount, habit: HabitWire) {
        for (entry in account.entries.filter { it.habitId == habit.id }) {
            account.put(blanked(entry.copy(deleted = true, updatedAt = entry.updatedAt + 1)))
        }
        for (entry in account.journalEntries.filter { it.habitId == habit.id }) {
            account.put(entry.copy(habitId = null, updatedAt = entry.updatedAt + 1))
        }
    }
}

internal fun jsonOf(row: WireRow): JsonObject {
    val rows = syncRowsOf(listOf(row))
    val all = WireJson.writing.encodeToJsonElement(SyncRows.serializer(), rows)
    val list = (all as JsonObject).getValue(keyOf(row).table.wire) as JsonArray
    return list.single() as JsonObject
}
