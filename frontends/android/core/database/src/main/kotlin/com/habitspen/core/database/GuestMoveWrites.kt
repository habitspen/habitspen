package com.habitspen.core.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.foldCase
import com.habitspen.core.model.trimWhiteSpace

/** What a guest's move into an account does to the tables (04c §2, stage-e-sync.md §7). */
public class GuestMoveWriter internal constructor(
    private val cache: StatementCache,
    private val changes: ChangeSetBuilder,
    private val sync: SyncWriter,
    private val onStatement: () -> Unit,
) {
    /**
     * Before the move: deletion markers go, every row waits to go up as new, and the main journal is
     * stamped [now], so its name and colour here win over the copy the server made at sign-up.
     */
    public fun prepare(now: Long) {
        sync.runAll(DropDeletedSql.all)
        sync.runAll(ResendSql.all)
        change(GuestMoveSql.STAMP_MAIN_JOURNAL, { it.prepare(GuestMoveSql.STAMP_MAIN_JOURNAL) }) { stmt ->
            stmt.bindLong(1, now)
        }
        changes.markJournalsChanged()
    }

    /**
     * After the download: when the account's main journal isn't the phone's own, the phone's entries
     * move into it and the phone's own goes.
     */
    public fun adoptAccountMainJournal(now: Long) {
        val account = cache.singleTextOrNull(GuestMoveSql.ACCOUNT_MAIN_JOURNAL) {
            it.prepare(GuestMoveSql.ACCOUNT_MAIN_JOURNAL)
        } ?: return
        val own = cache.singleTextOrNull(GuestMoveSql.OWN_MAIN_JOURNAL) { it.prepare(GuestMoveSql.OWN_MAIN_JOURNAL) }
        if (own == null) return
        change(GuestMoveSql.MOVE_ENTRIES, { it.prepare(GuestMoveSql.MOVE_ENTRIES) }) { stmt ->
            stmt.bindText(1, account)
            stmt.bindLong(2, now)
        }
        change(GuestMoveSql.DROP_OWN_MAIN_JOURNALS, { it.prepare(GuestMoveSql.DROP_OWN_MAIN_JOURNALS) }) { }
        changes.markJournalsChanged()
        changes.markJournalEntriesChanged()
    }

    /**
     * After the download: a Group of the phone's whose name the account has already, capitals and
     * outer spaces aside, becomes that one (G27).
     */
    public fun joinSameNamedGroups(now: Long) {
        val account = HashMap<String, String>()
        for ((id, name) in groupsBy(GuestMoveSql.ACCOUNT_GROUPS) { it.prepare(GuestMoveSql.ACCOUNT_GROUPS) }) {
            account.putIfAbsent(sameName(name), id)
        }
        for ((own, name) in groupsBy(GuestMoveSql.OWN_GROUPS) { it.prepare(GuestMoveSql.OWN_GROUPS) }) {
            val target = account[sameName(name)] ?: continue
            change(GuestMoveSql.MOVE_HABITS, { it.prepare(GuestMoveSql.MOVE_HABITS) }) { stmt ->
                stmt.bindText(1, target)
                stmt.bindLong(2, now)
                stmt.bindText(MOVE_FROM, own)
            }
            change(GuestMoveSql.DROP_GROUP, { it.prepare(GuestMoveSql.DROP_GROUP) }) { stmt -> stmt.bindText(1, own) }
            changes.markGroupsChanged()
            changes.markHabitsChanged()
        }
    }

    /** Entries whose journal is gone go into [main]. */
    public fun moveOrphansTo(main: JournalId, now: Long) {
        change(GuestMoveSql.MOVE_ORPHANS, { it.prepare(GuestMoveSql.MOVE_ORPHANS) }) { stmt ->
            stmt.bindText(1, main.value)
            stmt.bindLong(2, now)
        }
        if (cache.changes() > 0) changes.markJournalEntriesChanged()
    }

    private fun sameName(name: String): String = name.trimWhiteSpace().foldCase()

    private fun groupsBy(sql: String, prepare: (SQLiteConnection) -> SQLiteStatement): List<Pair<String, String>> =
        cache.use(key = sql, prepare = prepare) { stmt ->
            buildList { while (stmt.step()) add(stmt.getText(0) to stmt.getText(1)) }
        }

    private fun change(sql: String, prepare: (SQLiteConnection) -> SQLiteStatement, bind: (SQLiteStatement) -> Unit) {
        onStatement()
        cache.use(key = sql, prepare = prepare) { stmt ->
            bind(stmt)
            stmt.step()
        }
    }
}

private const val MOVE_FROM = 3

/** SQL of a guest's move. */
internal object GuestMoveSql {
    const val STAMP_MAIN_JOURNAL: String =
        "UPDATE journals SET updated_at = MAX(updated_at + 1, ?) WHERE is_main = 1"

    const val ACCOUNT_MAIN_JOURNAL: String =
        "SELECT id FROM journals WHERE is_main = 1 AND deleted = 0 AND known = 1 ORDER BY id LIMIT 1"

    const val OWN_MAIN_JOURNAL: String =
        "SELECT id FROM journals WHERE is_main = 1 AND deleted = 0 AND known = 0 LIMIT 1"

    const val MOVE_ENTRIES: String =
        "UPDATE journal_entries SET journal_id = ?, dirty = 1, updated_at = MAX(updated_at + 1, ?) " +
            "WHERE deleted = 0 AND (journal_id IS NULL OR journal_id IN " +
            "(SELECT id FROM journals WHERE is_main = 1 AND deleted = 0 AND known = 0))"

    const val DROP_OWN_MAIN_JOURNALS: String =
        "DELETE FROM journals WHERE is_main = 1 AND deleted = 0 AND known = 0"

    const val ACCOUNT_GROUPS: String =
        "SELECT id, name FROM groups WHERE deleted = 0 AND known = 1 ORDER BY position, name, id"

    const val OWN_GROUPS: String = "SELECT id, name FROM groups WHERE deleted = 0 AND known = 0"

    const val MOVE_HABITS: String =
        "UPDATE habits SET group_id = ?, dirty = 1, updated_at = MAX(updated_at + 1, ?) WHERE group_id = ?"

    const val DROP_GROUP: String = "DELETE FROM groups WHERE id = ?"

    const val MOVE_ORPHANS: String =
        "UPDATE journal_entries SET journal_id = ?, dirty = 1, updated_at = MAX(updated_at + 1, ?) " +
            "WHERE deleted = 0 AND (journal_id IS NULL OR journal_id NOT IN " +
            "(SELECT id FROM journals WHERE deleted = 0))"
}
