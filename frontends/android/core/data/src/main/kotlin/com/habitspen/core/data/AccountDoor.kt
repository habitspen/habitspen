package com.habitspen.core.data

import com.habitspen.core.database.GateResult
import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.SnapshotReads
import com.habitspen.core.database.tryReadOnReader
import com.habitspen.core.model.StoredSession
import com.habitspen.core.model.foldCase
import com.habitspen.core.model.normalizeServerAddress
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.network.ApiFailure
import com.habitspen.core.network.ApiResult
import com.habitspen.core.network.HabitsApi
import com.habitspen.core.syncprotocol.LogInBody
import com.habitspen.core.syncprotocol.LogInReply
import com.habitspen.core.syncprotocol.SignUpBody
import com.habitspen.core.syncprotocol.UserWire
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private const val DEVICE_NAME = "Android phone"
private const val EMAIL_TAKEN = "email_taken"
private val GOODBYE_TIME = 4.seconds
private val NO_ADDRESS = Problem("Enter the server address.")
private const val ACCOUNT_EXISTS = "An account already exists on this email. Log in to it, or choose another."

/** What the account's door works with. */
internal class AccountParts(
    val api: HabitsApi,
    val sessions: Sessions,
    val modes: ModeChanges,
    val db: HabitsDb,
    val scope: CoroutineScope,
)

/** Logging in and out, and everything a person without a sign-in can ask a server (AC-01 to AC-04). */
public class AccountDoor internal constructor(private val parts: AccountParts) {
    private val auth = parts.api.auth
    private val sessions = parts.sessions
    private val modes = parts.modes

    /** What Settings asks for the account in use. */
    public val actions: AccountActions = AccountActions(api = parts.api, sessions = sessions, modes = modes)

    /** What [server] offers. */
    public suspend fun features(server: String): Answer<ServerFeatures> = at(server) { address ->
        auth.features(address).toAnswer { ServerFeatures(signUp = it.signup, email = it.email) }
    }

    /**
     * Logs in. Nothing on the phone changes unless the answer is [LogInResult.LoggedIn] or
     * [LogInResult.Moving].
     */
    public suspend fun logIn(server: String, email: String, password: String): LogInResult {
        val address = normalizeServerAddress(server)
        if (address.isEmpty()) return LogInResult.Failed(NO_ADDRESS)
        val typed = email.trimWhiteSpace()
        val body = LogInBody(
            email = typed,
            password = password,
            deviceName = DEVICE_NAME,
            deviceId = sessions.deviceId(),
        )
        return when (val reply = auth.logIn(address, body)) {
            is ApiResult.Failed -> LogInResult.Failed(reply.failure.toProblem())
            is ApiResult.Ok -> welcome(address, reply.value, typed)
        }
    }

    /**
     * The guest has decided: with [addPhoneData] everything on the phone goes into the account, else
     * it is deleted and the account's data comes instead.
     *
     * Unless the answer is [LogInResult.LoggedIn] or [LogInResult.Moving], the phone is as it was and
     * the question still open: [choice] can be answered again, or cancelled.
     */
    public suspend fun finishGuestLogIn(choice: GuestChoice, addPhoneData: Boolean): LogInResult = when {
        !addPhoneData -> modes.enter(choice.session, choice.user)
        else -> guestPhone()?.let { move(choice.session, choice.user, it) } ?: modes.enter(choice.session, choice.user)
    }

    /** The guest closed the question: the phone stays as it was. */
    public fun cancelGuestLogIn(choice: GuestChoice) {
        sayGoodbye(choice.session)
    }

    /**
     * Makes an account and answers what happens next. A guest's main journal goes with it, and the
     * phone remembers [email], so that logging in to it later moves the guest's data there.
     */
    public suspend fun signUp(server: String, email: String, password: String, name: String): Answer<String> =
        at(server) { address ->
            val typed = email.trimWhiteSpace()
            val mainJournal = readOrNull { if (isGuest()) journals().firstOrNull { it.isMain }?.id?.value else null }
            val body = SignUpBody(
                email = typed,
                password = password,
                displayName = name.trimWhiteSpace(),
                mainJournalId = mainJournal,
            )
            val answer = auth.signUp(address, body).toAnswer { it }
            when {
                answer is Answer.Ok -> modes.signedUp(server = address, email = typed)

                mainJournal != null && answer is Answer.No && answer.problem.code == EMAIL_TAKEN ->
                    return@at Answer.No(answer.problem.copy(message = ACCOUNT_EXISTS))
            }
            answer
        }

    /** Sends the email that confirms an address once more. */
    public suspend fun resendConfirmation(server: String, email: String): Answer<String> =
        at(server) { address -> auth.resend(server = address, email = email.trimWhiteSpace()).toAnswer { it } }

    /** Sends a code for choosing a new password. */
    public suspend fun sendResetCode(server: String, email: String): Answer<String> =
        at(server) { address -> auth.forgot(server = address, email = email.trimWhiteSpace()).toAnswer { it } }

    /** Checks the code from the email. */
    public suspend fun checkResetCode(server: String, email: String, code: String): Answer<ResetTicket> =
        at(server) { address ->
            auth.checkCode(server = address, email = email.trimWhiteSpace(), code = code)
                .toAnswer { ResetTicket(it.token) }
        }

    /** Sets a new password. Every device is signed out by it. */
    public suspend fun resetPassword(server: String, ticket: ResetTicket, password: String): Answer<Unit> =
        at(server) { address ->
            auth.reset(server = address, ticket = ticket.token, newPassword = password).toAnswer { }
        }

    /**
     * Logs out and removes the account's data from the phone, at once and also without a connection.
     * A phone that still holds a guest's data on its way into the account is asked about first.
     */
    public suspend fun signOut(evenIfMoveUnfinished: Boolean = false): SignOutResult {
        val session = sessions.current
        val unfinished = modes.signOut(evenIfMoveUnfinished)
        if (unfinished != null) return SignOutResult.MoveUnfinished(unfinished)
        if (session != null) sayGoodbye(session)
        return SignOutResult.SignedOut
    }

    /** Asks the server for the account's address, name and choice about emails. */
    public suspend fun refresh() {
        val session = sessions.current ?: return
        when (val me = parts.api.account.me(session)) {
            is ApiResult.Ok -> modes.remember(session, me.value)

            is ApiResult.Failed -> {
                val failure = me.failure
                if (failure is ApiFailure.Unauthorized) modes.refused(session, failure.accountDeleted)
            }
        }
    }

    /**
     * The account a guest's data was on its way into when the phone was signed out, or null. Ask the
     * person before `startGuest` (choice C14).
     */
    public suspend fun unfinishedMove(): String? =
        if (sessions.current != null) null else readOrNull { owner()?.takeIf { it.moving }?.email }

    private suspend fun welcome(address: String, reply: LogInReply, typed: String): LogInResult {
        val session = StoredSession(server = address, userId = reply.user.id, token = reply.token)
        val phone = guestPhone()
        return when {
            phone == null || (phone.isEmpty && !phone.isFor(address, typed)) -> enter(session, reply.user)

            phone.isFor(address, typed) -> move(session, reply.user, phone).also {
                if (it != LogInResult.Moving) sayGoodbye(session)
            }

            else -> LogInResult.Choose(GuestChoice(session, reply.user, phone.summary))
        }
    }

    private suspend fun enter(session: StoredSession, user: UserWire): LogInResult =
        modes.enter(session, user).also { if (it != LogInResult.LoggedIn) sayGoodbye(session) }

    private suspend fun move(session: StoredSession, user: UserWire, phone: GuestPhone): LogInResult =
        when (val room = RoomCheck(parts.api, session).of(phone)) {
            Room.Enough -> modes.move(session, user)
            is Room.TooLittle -> LogInResult.DoesNotFit(room.message)
            is Room.Unknown -> LogInResult.Failed(room.failure.toProblem())
        }

    private suspend fun guestPhone(): GuestPhone? = readOrNull { guestPhone() }

    /** Whether the account was made on this phone, for this data. */
    private fun GuestPhone.isFor(address: String, email: String): Boolean =
        pendingServer == address && pendingEmail?.trimWhiteSpace()?.foldCase() == email.foldCase()

    private fun SnapshotReads.isGuest(): Boolean = meta(MetaKey.MODE) == MODE_GUEST

    // The person doesn't wait for it, and nothing on this phone uses the sign-in any more.
    private fun sayGoodbye(session: StoredSession) {
        parts.scope.launch { withTimeoutOrNull(GOODBYE_TIME) { auth.logOut(session) } }
    }

    private suspend fun <T> readOrNull(block: SnapshotReads.() -> T?): T? =
        (parts.db.tryReadOnReader(block) as? GateResult.Ok)?.value

    private inline fun <T> at(server: String, ask: (address: String) -> Answer<T>): Answer<T> {
        val address = normalizeServerAddress(server)
        return if (address.isEmpty()) Answer.No(NO_ADDRESS) else ask(address)
    }
}
