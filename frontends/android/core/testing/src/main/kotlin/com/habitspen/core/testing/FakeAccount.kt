package com.habitspen.core.testing

import com.habitspen.core.data.AccountEvent
import com.habitspen.core.data.AiConnection
import com.habitspen.core.data.AiRight
import com.habitspen.core.syncprotocol.ActivityWire
import com.habitspen.core.syncprotocol.CategoryWire
import com.habitspen.core.syncprotocol.ConnectionWire
import com.habitspen.core.syncprotocol.DayNoteWire
import com.habitspen.core.syncprotocol.DeviceWire
import com.habitspen.core.syncprotocol.EntryWire
import com.habitspen.core.syncprotocol.GroupWire
import com.habitspen.core.syncprotocol.HabitWire
import com.habitspen.core.syncprotocol.JournalEntryWire
import com.habitspen.core.syncprotocol.JournalWire
import com.habitspen.core.syncprotocol.PermissionsWire
import com.habitspen.core.syncprotocol.PromptWire
import com.habitspen.core.syncprotocol.SegmentWire
import com.habitspen.core.syncprotocol.SyncRows
import com.habitspen.core.syncprotocol.SyncTable
import com.habitspen.core.syncprotocol.WireRow
import com.habitspen.core.syncprotocol.tableOf
import java.time.Instant

/** Where a row is kept: its table and its key in it. */
internal data class RowKey(val table: SyncTable, val key: String)

internal data class StoredRow(val row: WireRow, val rev: Long)

/** One account of a [FakeServer], with its rows and the numbers that say in which order they changed. */
public class FakeAccount internal constructor(
    /** Its number. */
    public val id: Long,
    /** Its address. */
    public val email: String,
) {
    /** Its password. */
    public var password: String = ""
        internal set

    /** The person's name. */
    public var name: String = ""

    /** Whether the address is confirmed; without it nobody gets in. */
    public var confirmed: Boolean = true

    /** Whether log-ins on new devices are told by email. */
    public var signInEmails: Boolean = false

    private val signIns = mutableListOf<DeviceWire>()
    private val events = mutableListOf<ActivityWire>()
    private val apps = mutableListOf<ConnectionWire>()
    internal val devices: List<DeviceWire>
        get() = signIns
    internal val activity: List<ActivityWire>
        get() = events
    internal val connections: List<ConnectionWire>
        get() = apps

    /** The signed-in devices the server lists, by their IDs. */
    public val deviceIds: List<String>
        get() = devices.map { it.id }

    /** Lists a signed-in device; [isThisPhone] marks the one that asks. */
    public fun signedIn(id: String, name: String, platform: String, lastUsedAt: Instant, isThisPhone: Boolean = false) {
        signIns += DeviceWire(
            id = id,
            deviceName = name,
            platform = platform,
            lastUsedAt = lastUsedAt.toEpochMilli(),
            current = isThisPhone,
        )
    }

    /** Puts an event into Recent activity, after the ones already there: newest first. */
    public fun happened(event: AccountEvent) {
        events += ActivityWire(
            id = event.id,
            at = event.at.toEpochMilli(),
            kind = event.kind,
            title = event.title,
            device = event.device,
            ip = event.ip,
            current = event.isThisPhone,
        )
    }

    /** What each connected app or key may do, by its name. */
    public val rights: Map<String, Set<AiRight>>
        get() = apps.associate { it.name to rightsOf(it.permissions) }

    /** Connects an app that signed in, or an access key. */
    public fun connected(connection: AiConnection) {
        val last = connection.lastUsedAt
        connect(
            ConnectionWire(
                id = connection.id,
                kind = if (connection.isApp) "oauth" else "key",
                name = connection.name,
                tokenPrefix = connection.keyStart,
                permissions = PermissionsWire(
                    canLogHabits = AiRight.LOG_HABITS in connection.rights,
                    canWriteHabits = AiRight.WRITE_HABITS in connection.rights,
                    canReadJournal = AiRight.READ_JOURNAL in connection.rights,
                    canWriteJournal = AiRight.WRITE_JOURNAL in connection.rights,
                    canArchiveHabits = AiRight.ARCHIVE_HABITS in connection.rights,
                ),
                createdAt = connection.createdAt.toEpochMilli(),
                lastUsedAt = last?.toEpochMilli(),
            ),
        )
    }

    private fun rightsOf(permissions: PermissionsWire): Set<AiRight> = setOfNotNull(
        AiRight.LOG_HABITS.takeIf { permissions.canLogHabits },
        AiRight.WRITE_HABITS.takeIf { permissions.canWriteHabits },
        AiRight.READ_JOURNAL.takeIf { permissions.canReadJournal },
        AiRight.WRITE_JOURNAL.takeIf { permissions.canWriteJournal },
        AiRight.ARCHIVE_HABITS.takeIf { permissions.canArchiveHabits },
    )

    internal fun signOut(which: (DeviceWire) -> Boolean) {
        signIns.removeAll(which)
    }

    internal fun disconnect(id: String) {
        apps.removeAll { it.id == id }
    }

    /** Lists [connection], in place of the one with its ID. */
    internal fun connect(connection: ConnectionWire) {
        val at = apps.indexOfFirst { it.id == connection.id }
        if (at < 0) apps += connection else apps[at] = connection
    }

    private val stored = LinkedHashMap<RowKey, StoredRow>()
    internal val rows: Map<RowKey, StoredRow>
        get() = stored
    internal var rev: Long = 0
        private set
    internal var purgedRev: Long = 0
        private set

    /** The live rows of [table], in the order they were last changed. */
    public fun rows(table: SyncTable): List<WireRow> =
        rows.filterKeys { it.table == table }.values.filterNot { it.row.deleted }.sortedBy { it.rev }.map { it.row }

    /** Its habits. */
    public val habits: List<HabitWire>
        get() = rows(SyncTable.HABITS).filterIsInstance<HabitWire>()

    /** What was logged. */
    public val entries: List<EntryWire>
        get() = rows(SyncTable.ENTRIES).filterIsInstance<EntryWire>()

    /** Its journals. */
    public val journals: List<JournalWire>
        get() = rows(SyncTable.JOURNALS).filterIsInstance<JournalWire>()

    /** Its journal entries. */
    public val journalEntries: List<JournalEntryWire>
        get() = rows(SyncTable.JOURNAL_ENTRIES).filterIsInstance<JournalEntryWire>()

    /** Its notes of days. */
    public val dayNotes: List<DayNoteWire>
        get() = rows(SyncTable.DAY_NOTES).filterIsInstance<DayNoteWire>()

    /** Its Groups. */
    public val groups: List<GroupWire>
        get() = rows(SyncTable.GROUPS).filterIsInstance<GroupWire>()

    /** Puts [row] into the account, as if another device had sent it. */
    public fun put(row: WireRow) {
        stored[keyOf(row)] = StoredRow(row = row, rev = ++rev)
    }

    internal fun putBack(rows: Map<RowKey, StoredRow>, rev: Long) {
        stored.clear()
        stored += rows
        this.rev = rev
    }

    internal fun alive(table: SyncTable, key: String?): Boolean =
        key != null && rows[RowKey(table, key)]?.row?.deleted == false

    /** Forgets every deletion, as the server's housekeeping does after 90 days. */
    public fun forgetDeletions() {
        stored.values.removeAll { it.row.deleted }
        purgedRev = rev
    }
}

internal fun keyOf(row: WireRow): RowKey = RowKey(
    table = tableOf(row),
    key = when (row) {
        is CategoryWire -> row.id
        is GroupWire -> row.id
        is HabitWire -> row.id
        is EntryWire -> "${row.habitId}|${row.day}"
        is DayNoteWire -> row.day
        is JournalWire -> row.id
        is PromptWire -> row.id
        is JournalEntryWire -> row.id
    },
)

/** A deletion as the server keeps it: without a word of what was there (`store.blanked`). */
internal fun blanked(row: WireRow): WireRow = when (row) {
    is CategoryWire -> CategoryWire(id = row.id, name = "", updatedAt = row.updatedAt, deleted = true)

    is GroupWire -> GroupWire(id = row.id, updatedAt = row.updatedAt, deleted = true)

    is HabitWire -> HabitWire(
        id = row.id,
        name = "",
        kind = row.kind,
        schedule = listOf(SegmentWire(start = row.startDate, weekdays = 127)),
        startDate = row.startDate,
        updatedAt = row.updatedAt,
        deleted = true,
    )

    is EntryWire -> row.copy(value = 0, note = "", known = false)

    is DayNoteWire -> row.copy(note = "", known = false)

    is JournalWire -> JournalWire(id = row.id, updatedAt = row.updatedAt, deleted = true)

    is PromptWire -> PromptWire(id = row.id, updatedAt = row.updatedAt, deleted = true)

    is JournalEntryWire -> JournalEntryWire(
        id = row.id,
        day = row.day,
        entryAt = row.entryAt,
        updatedAt = row.updatedAt,
        deleted = true,
    )
}

/** The same row without the word `known`, which only a request carries. */
internal fun stored(row: WireRow): WireRow = when (row) {
    is CategoryWire -> row.copy(known = false)
    is GroupWire -> row.copy(known = false)
    is HabitWire -> row.copy(known = false)
    is EntryWire -> row.copy(known = false)
    is DayNoteWire -> row.copy(known = false)
    is JournalWire -> row.copy(known = false)
    is PromptWire -> row.copy(known = false)
    is JournalEntryWire -> row.copy(known = false)
}

internal fun syncRowsOf(rows: Collection<WireRow>): SyncRows = SyncRows(
    routines = rows.filterIsInstance<CategoryWire>(),
    groups = rows.filterIsInstance<GroupWire>(),
    habits = rows.filterIsInstance<HabitWire>(),
    entries = rows.filterIsInstance<EntryWire>(),
    dayNotes = rows.filterIsInstance<DayNoteWire>(),
    journals = rows.filterIsInstance<JournalWire>(),
    journalPrompts = rows.filterIsInstance<PromptWire>(),
    journalEntries = rows.filterIsInstance<JournalEntryWire>(),
)
