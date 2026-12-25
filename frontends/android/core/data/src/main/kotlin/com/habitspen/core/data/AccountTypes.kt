package com.habitspen.core.data

import com.habitspen.core.model.StoredSession
import com.habitspen.core.network.ApiFailure
import com.habitspen.core.network.ApiResult
import com.habitspen.core.network.HabitsApi
import com.habitspen.core.syncprotocol.UserWire
import kotlin.time.Duration

/** The way to a server, and where the sign-in is kept. */
public class ServerAccess(internal val api: HabitsApi, internal val sessions: SessionStore)

/** Why something about an account didn't work, ready to show. */
public data class Problem(
    /** In today's app's words. */
    val message: String,
    /** The server's short name for it, such as `email_unverified`. */
    val code: String? = null,
    /** How long the server wants to be left alone. */
    val retryAfter: Duration? = null,
    /** True when the server wasn't reached. */
    val offline: Boolean = false,
)

/** What a question to the server came to. */
public sealed interface Answer<out T> {
    /** It worked. */
    public data class Ok<out T>(
        /** What came back. */
        val value: T,
    ) : Answer<T>

    /** It didn't. */
    public data class No(
        /** Why. */
        val problem: Problem,
    ) : Answer<Nothing>
}

/** What a server offers to someone without an account. */
public data class ServerFeatures(
    /** New accounts. */
    val signUp: Boolean,
    /** Emails, so also a new password. */
    val email: Boolean,
)

/** What a log-in came to. */
public sealed interface LogInResult {
    /** The phone holds the account's data, or begins to download it. */
    public data object LoggedIn : LogInResult

    /** As [LoggedIn], and the guest's data is on its way into the account. */
    public data object Moving : LogInResult

    /** A guest has to decide what becomes of the phone's data. Nothing has changed yet. */
    public data class Choose(
        /** Hand it to `finishGuestLogIn` or `cancelGuestLogIn`. */
        val choice: GuestChoice,
    ) : LogInResult

    /** The phone still holds a guest's data on its way into another account (C14). Nothing has changed. */
    public data class UnfinishedMove(
        /** That account's address. */
        val email: String,
    ) : LogInResult

    /** The account has no room for the phone's data. Nothing has changed. */
    public data class DoesNotFit(
        /** What doesn't fit, ready to show. */
        val message: String,
    ) : LogInResult

    /** It didn't work. Nothing has changed. */
    public data class Failed(
        /** Why. */
        val problem: Problem,
    ) : LogInResult
}

/** A guest logged in to an account that wasn't made on this phone. Kept in memory only. */
public class GuestChoice internal constructor(
    internal val session: StoredSession,
    internal val user: UserWire,
    /** What the phone holds: "12 habits, 3 routines and 40 journal entries". */
    public val summary: String,
) {
    /** The account's address. */
    public val email: String
        get() = user.email
}

/** Allows one new password. */
public class ResetTicket internal constructor(internal val token: String)

/** What logging out came to. */
public sealed interface SignOutResult {
    /** The phone is signed out and empty. */
    public data object SignedOut : SignOutResult

    /** The phone still holds data that hasn't reached this account (C14). Nothing has changed. */
    public data class MoveUnfinished(
        /** The account's address. */
        val email: String,
    ) : SignOutResult
}

/** Why the phone isn't signed in any more; Log in says it once. */
public enum class SessionEnd {
    /** The server doesn't know this sign-in any more. Everything is still on the phone. */
    SIGNED_OUT,

    /** The account was deleted elsewhere, and its data here with it. */
    ACCOUNT_DELETED,

    /** The account was deleted on this phone. */
    DELETED_HERE,

    /** Signed out in the middle of a guest's move, which goes on after logging in. */
    FINISH_MOVE,
}

internal fun ApiFailure.toProblem(): Problem = Problem(
    message = message,
    code = code,
    retryAfter = (this as? ApiFailure.RateLimited)?.retryAfter,
    offline = this is ApiFailure.Offline || this is ApiFailure.Timeout,
)

internal inline fun <T, R> ApiResult<T>.toAnswer(value: (T) -> R): Answer<R> = when (this) {
    is ApiResult.Ok -> Answer.Ok(value(this.value))
    is ApiResult.Failed -> Answer.No(failure.toProblem())
}
