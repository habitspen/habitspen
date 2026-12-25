package com.habitspen.core.network

import com.habitspen.core.model.StoredSession
import com.habitspen.core.syncprotocol.AccountGroup
import com.habitspen.core.syncprotocol.AccountHabit
import com.habitspen.core.syncprotocol.AccountItem
import com.habitspen.core.syncprotocol.AccountJournal
import com.habitspen.core.syncprotocol.AccountJournalPage
import com.habitspen.core.syncprotocol.SyncReply
import com.habitspen.core.syncprotocol.SyncRequest
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer

/** Sync, and the account's lists for the check for room. */
public class SyncApi internal constructor(private val calls: ApiCalls) {

    /** Sends what changed here and brings what changed there. */
    public suspend fun sync(session: StoredSession, request: SyncRequest): ApiResult<SyncReply> = calls.send(
        to = Target(session),
        ask = Ask.repeatablePost("/sync", SyncRequest.serializer(), request),
        reply = SyncReply.serializer(),
        within = calls.times.large,
    )

    /** Every habit, archived ones too. */
    public suspend fun habits(session: StoredSession): ApiResult<List<AccountHabit>> =
        list(session, path = "/habits", AccountHabit.serializer())

    /** Every Routine. */
    public suspend fun routines(session: StoredSession): ApiResult<List<AccountItem>> =
        list(session, path = "/categories", AccountItem.serializer())

    /** Every Group. */
    public suspend fun groups(session: StoredSession): ApiResult<List<AccountGroup>> =
        list(session, path = "/groups", AccountGroup.serializer())

    /** Every journal, the main one too. */
    public suspend fun journals(session: StoredSession): ApiResult<List<AccountJournal>> =
        list(session, path = "/journals", AccountJournal.serializer())

    /** Every prompt of the person's own. */
    public suspend fun prompts(session: StoredSession): ApiResult<List<AccountItem>> =
        list(session, path = "/journal/prompts", AccountItem.serializer())

    /** Journal entries from [start] to [end], both days included, all of them without. */
    public suspend fun journalPage(
        session: StoredSession,
        start: String?,
        end: String?,
        offset: Int,
        limit: Int,
    ): ApiResult<AccountJournalPage> {
        val days = listOfNotNull(start?.let { "start=$it" }, end?.let { "end=$it" })
        val query = (days + "offset=$offset" + "limit=$limit").joinToString("&")
        return calls.send(Target(session), Ask.get("/journal?$query"), AccountJournalPage.serializer())
    }

    private suspend fun <T> list(session: StoredSession, path: String, row: KSerializer<T>): ApiResult<List<T>> =
        calls.send(Target(session), Ask.get(path), ListSerializer(row))
}
