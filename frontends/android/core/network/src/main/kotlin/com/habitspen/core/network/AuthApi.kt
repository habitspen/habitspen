package com.habitspen.core.network

import com.habitspen.core.model.StoredSession
import com.habitspen.core.syncprotocol.CodeBody
import com.habitspen.core.syncprotocol.EmailBody
import com.habitspen.core.syncprotocol.LogInBody
import com.habitspen.core.syncprotocol.LogInReply
import com.habitspen.core.syncprotocol.ResetBody
import com.habitspen.core.syncprotocol.ServerFeatures
import com.habitspen.core.syncprotocol.SignUpBody
import com.habitspen.core.syncprotocol.TicketReply

/** Getting into an account, and out of it. Only [logOut] needs a session. */
public class AuthApi internal constructor(private val calls: ApiCalls) {

    /** What [server] can do. One that answers something else can do nothing. */
    public suspend fun features(server: String): ApiResult<ServerFeatures> {
        val result = calls.send(open(server), Ask.get("/auth/features"), ServerFeatures.serializer())
        val answeredElse = result is ApiResult.Failed && result.failure is ApiFailure.BadReply
        return if (answeredElse) ApiResult.Ok(ServerFeatures()) else result
    }

    /** Logs this phone in. */
    public suspend fun logIn(server: String, body: LogInBody): ApiResult<LogInReply> =
        calls.send(open(server), Ask.post("/auth/login", LogInBody.serializer(), body), LogInReply.serializer())

    /** Ends [session] on the server. */
    public suspend fun logOut(session: StoredSession): ApiResult<Unit> =
        calls.sendOnly(Target(session), Ask.post("/auth/logout"), within = calls.times.logOut)

    /** Makes an account, and answers what to do next. */
    public suspend fun signUp(server: String, body: SignUpBody): ApiResult<String> =
        calls.sentence(open(server), Ask.post("/auth/signup", SignUpBody.serializer(), body))

    /** Sends the email that confirms an address again. */
    public suspend fun resend(server: String, email: String): ApiResult<String> =
        calls.sentence(open(server), Ask.post("/auth/verify/resend", EmailBody.serializer(), EmailBody(email)))

    /** Emails a code for a new password. */
    public suspend fun forgot(server: String, email: String): ApiResult<String> =
        calls.sentence(open(server), Ask.post("/auth/password/forgot", EmailBody.serializer(), EmailBody(email)))

    /** Swaps the emailed code for what [reset] takes. */
    public suspend fun checkCode(server: String, email: String, code: String): ApiResult<TicketReply> = calls.send(
        to = open(server),
        ask = Ask.post("/auth/password/code", CodeBody.serializer(), CodeBody(email = email, code = code)),
        reply = TicketReply.serializer(),
    )

    /** Sets the new password. */
    public suspend fun reset(server: String, ticket: String, newPassword: String): ApiResult<Unit> = calls.sendOnly(
        to = open(server),
        ask = Ask.post(
            path = "/auth/password/reset",
            serializer = ResetBody.serializer(),
            body = ResetBody(token = ticket, newPassword = newPassword),
        ),
    )

    private fun open(server: String) = Target(server = server, token = null)
}
