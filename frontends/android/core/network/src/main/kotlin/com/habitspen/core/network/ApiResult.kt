package com.habitspen.core.network

import kotlin.time.Duration

/** What a request came to. Nothing is ever thrown out of this module (ADR 0003). */
public sealed interface ApiResult<out T> {
    /** The server did it. */
    public data class Ok<out T>(
        /** What it answered. */
        val value: T,
    ) : ApiResult<T>

    /** It didn't happen, or nobody knows. */
    public data class Failed(
        /** Why. */
        val failure: ApiFailure,
    ) : ApiResult<Nothing>
}

/** Why a request failed, with the words the person sees (stage-e-sync.md §2). */
public sealed interface ApiFailure {
    /** Ready to show, in today's app's words. */
    public val message: String

    /** The server's short name for a refusal the app acts on, such as `email_unverified`. */
    public val code: String?
        get() = null

    /** No connection, or none that is secure. */
    public data class Offline(override val message: String) : ApiFailure

    /** The time ran out. */
    public data class Timeout(override val message: String) : ApiFailure

    /** An `http://` address where only `https://` is allowed. Nothing was sent. */
    public data class NotHttps(override val message: String) : ApiFailure

    /** An address that isn't one. Nothing was sent. */
    public data class BadAddress(override val message: String) : ApiFailure

    /** `401`: the session is over, or the password was wrong. */
    public data class Unauthorized(
        override val message: String,
        /** True when the account itself is gone. */
        val accountDeleted: Boolean,
        override val code: String?,
    ) : ApiFailure

    /** This version of the app is too old for the server. */
    public data class UpdateRequired(override val message: String, override val code: String?) : ApiFailure

    /** Asked too often. */
    public data class RateLimited(
        override val message: String,
        /** How long the server wants to be left alone, if it said. */
        val retryAfter: Duration?,
        override val code: String?,
    ) : ApiFailure

    /** The server said no. */
    public data class Refused(
        /** The HTTP status. */
        val status: Int,
        override val message: String,
        override val code: String?,
    ) : ApiFailure

    /** The server, or what stands before it, had a problem of its own. */
    public data class Server(
        /** The HTTP status. */
        val status: Int,
        override val message: String,
        override val code: String?,
    ) : ApiFailure

    /** An answer that no Habits Pen server gives. */
    public data class BadReply(override val message: String) : ApiFailure
}
