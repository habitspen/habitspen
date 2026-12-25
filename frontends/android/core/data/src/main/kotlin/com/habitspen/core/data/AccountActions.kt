package com.habitspen.core.data

import com.habitspen.core.model.StoredSession
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.network.ApiFailure
import com.habitspen.core.network.ApiResult
import com.habitspen.core.network.HabitsApi
import com.habitspen.core.syncprotocol.UserWire

/**
 * What Settings asks the server for the account in use (stage-e.md §3.2). Nothing on the phone
 * changes but the account's address, name and choice about emails, and all of it once the account
 * is deleted. An answer that the sign-in is over ends it here just as in a sync.
 */
public class AccountActions internal constructor(
    private val api: HabitsApi,
    private val sessions: Sessions,
    private val modes: ModeChanges,
) {
    /** Changes the person's name. */
    public suspend fun rename(name: String): Answer<Unit> =
        remembering { api.account.rename(it, name.trimWhiteSpace()) }

    /** Turns the emails about new sign-ins on or off. */
    public suspend fun setSignInEmails(on: Boolean): Answer<Unit> = remembering { api.account.signInEmails(it, on) }

    /** Changes the password, which signs out every other device. */
    public suspend fun changePassword(current: String, new: String): Answer<Unit> =
        ask({ api.account.changePassword(session = it, current = current, new = new) }) { }

    /** Sends a link to the new address and answers what happens next. */
    public suspend fun changeEmail(email: String, password: String): Answer<String> =
        ask({ api.account.changeEmail(session = it, newEmail = email.trimWhiteSpace(), password = password) }) { it }

    /** Deletes the account, and then everything of it on this phone. */
    public suspend fun deleteAccount(password: String): Answer<Unit> {
        val session = sessions.current ?: return SIGNED_OUT
        val answer = ask({ api.account.delete(session, password) }) { }
        if (answer is Answer.Ok) modes.deletedHere(session)
        return answer
    }

    /** The devices that are signed in, as the server orders them. */
    public suspend fun devices(): Answer<List<SignedInDevice>> =
        ask({ api.account.devices(it) }) { devices -> devices.map { it.toDevice() } }

    /** Signs out one device. */
    public suspend fun signOutDevice(id: String): Answer<Unit> = ask({ api.account.signOutDevice(it, id) }) { }

    /** Signs out every device but this phone. */
    public suspend fun signOutOthers(): Answer<Unit> = ask({ api.account.signOutOthers(it) }) { }

    /** What happened in the account, [limit] things from the [offset]th on. */
    public suspend fun activity(offset: Int, limit: Int): Answer<AccountEvents> =
        ask({ api.account.activity(session = it, offset = offset, limit = limit) }) { page ->
            AccountEvents(items = page.items.map { it.toEvent() }, hasMore = page.more)
        }

    /** The apps and keys that are connected. */
    public suspend fun connections(): Answer<AiConnections> = ask({ api.ai.connections(it) }) { reply ->
        AiConnections(
            serverUrl = reply.serverUrl,
            limit = reply.maxConnections,
            items = reply.connections.map { it.toConnection() },
        )
    }

    /** Makes an access key. */
    public suspend fun createKey(name: String, rights: Set<AiRight>): Answer<NewAiKey> =
        ask({ api.ai.createKey(session = it, name = name.trimWhiteSpace(), permissions = rights.toWire()) }) {
            NewAiKey(connection = it.connection.toConnection(), secret = it.secret)
        }

    /** Changes one thing a connection may do. */
    public suspend fun setPermission(id: String, right: AiRight, on: Boolean): Answer<AiConnection> =
        ask({ api.ai.setPermission(session = it, id = id, permission = right.wire, on = on) }) { it.toConnection() }

    /** Ends a connection. */
    public suspend fun revoke(id: String): Answer<Unit> = ask({ api.ai.revoke(it, id) }) { }

    private suspend fun remembering(call: suspend (StoredSession) -> ApiResult<UserWire>): Answer<Unit> {
        val session = sessions.current ?: return SIGNED_OUT
        return when (val answer = ask({ call(session) }) { it }) {
            is Answer.No -> answer

            is Answer.Ok -> {
                modes.remember(session, answer.value)
                Answer.Ok(Unit)
            }
        }
    }

    private suspend inline fun <T, R> ask(
        crossinline call: suspend (StoredSession) -> ApiResult<T>,
        value: (T) -> R,
    ): Answer<R> {
        val session = sessions.current ?: return SIGNED_OUT
        val result = call(session)
        val failure = (result as? ApiResult.Failed)?.failure
        if (failure is ApiFailure.Unauthorized) modes.refused(session, failure.accountDeleted)
        return result.toAnswer(value)
    }

    private companion object {
        val SIGNED_OUT = Answer.No(Problem("You were signed out. Log in again to keep syncing."))
    }
}
