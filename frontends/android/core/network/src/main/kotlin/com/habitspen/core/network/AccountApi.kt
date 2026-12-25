package com.habitspen.core.network

import com.habitspen.core.model.StoredSession
import com.habitspen.core.syncprotocol.ActivityPage
import com.habitspen.core.syncprotocol.DeviceWire
import com.habitspen.core.syncprotocol.EmailChangeBody
import com.habitspen.core.syncprotocol.NameBody
import com.habitspen.core.syncprotocol.PasswordBody
import com.habitspen.core.syncprotocol.PasswordChangeBody
import com.habitspen.core.syncprotocol.SignInEmailsBody
import com.habitspen.core.syncprotocol.UserWire
import kotlinx.serialization.builtins.ListSerializer

/** The account of a session. */
public class AccountApi internal constructor(private val calls: ApiCalls) {

    /** The account as the server has it now. */
    public suspend fun me(session: StoredSession): ApiResult<UserWire> =
        calls.send(Target(session), Ask.get("/auth/me"), UserWire.serializer())

    /** Changes the person's name. */
    public suspend fun rename(session: StoredSession, name: String): ApiResult<UserWire> = calls.send(
        to = Target(session),
        ask = Ask.patch("/auth/me", NameBody.serializer(), NameBody(name)),
        reply = UserWire.serializer(),
    )

    /** Turns the emails about new devices on or off. */
    public suspend fun signInEmails(session: StoredSession, on: Boolean): ApiResult<UserWire> = calls.send(
        to = Target(session),
        ask = Ask.patch("/auth/me", SignInEmailsBody.serializer(), SignInEmailsBody(on)),
        reply = UserWire.serializer(),
    )

    /** Changes the password. */
    public suspend fun changePassword(session: StoredSession, current: String, new: String): ApiResult<Unit> =
        calls.sendOnly(
            to = Target(session),
            ask = Ask.post(
                path = "/auth/password",
                serializer = PasswordChangeBody.serializer(),
                body = PasswordChangeBody(currentPassword = current, newPassword = new),
            ),
        )

    /** Asks for another address, and answers what to do next. */
    public suspend fun changeEmail(session: StoredSession, newEmail: String, password: String): ApiResult<String> =
        calls.sentence(
            to = Target(session),
            ask = Ask.post(
                path = "/auth/email",
                serializer = EmailChangeBody.serializer(),
                body = EmailChangeBody(newEmail = newEmail, password = password),
            ),
        )

    /** Deletes the account and everything in it. */
    public suspend fun delete(session: StoredSession, password: String): ApiResult<Unit> =
        calls.sendOnly(Target(session), Ask.post("/auth/delete", PasswordBody.serializer(), PasswordBody(password)))

    /** Every device that is signed in. */
    public suspend fun devices(session: StoredSession): ApiResult<List<DeviceWire>> =
        calls.send(Target(session), Ask.get("/auth/sessions"), ListSerializer(DeviceWire.serializer()))

    /** Signs one device out. */
    public suspend fun signOutDevice(session: StoredSession, id: String): ApiResult<Unit> =
        calls.sendOnly(Target(session), Ask.delete("/auth/sessions/$id"))

    /** Signs every other device out. */
    public suspend fun signOutOthers(session: StoredSession): ApiResult<Unit> =
        calls.sendOnly(Target(session), Ask.post("/auth/sessions/revoke-others"))

    /** One page of Recent activity. */
    public suspend fun activity(session: StoredSession, offset: Int, limit: Int): ApiResult<ActivityPage> = calls.send(
        to = Target(session),
        ask = Ask.get("/auth/activity?offset=$offset&limit=$limit"),
        reply = ActivityPage.serializer(),
    )
}
