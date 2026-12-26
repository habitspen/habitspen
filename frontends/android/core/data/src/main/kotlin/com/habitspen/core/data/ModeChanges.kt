package com.habitspen.core.data

import com.habitspen.core.database.ExclusiveTurn
import com.habitspen.core.database.GateResult
import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.database.WriteGate
import com.habitspen.core.database.WriteTx
import com.habitspen.core.model.StoredSession
import com.habitspen.core.syncprotocol.UserWire
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.Clock

/** What every change of whose phone this is works with. */
internal class ModeParts(
    val clock: Clock,
    val newId: () -> String,
    val steps: StoreStepHooks,
    val cleanUp: suspend () -> Unit,
    val onBroken: (OpenProblem) -> Unit,
)

/**
 * Everything that changes whose phone this is: a guest begins, someone logs in or out, an account
 * ends, data goes. Each is one exclusive turn, and once begun it isn't cancelled (04c §1.3, §3).
 */
internal class ModeChanges(
    private val gate: WriteGate,
    private val sessions: Sessions,
    private val engine: SyncEngine,
    private val parts: ModeParts,
) {
    /** Makes a signed-out phone a guest's. */
    suspend fun startGuest(evenIfMoveUnfinished: Boolean): WriteResult<Unit> = change {
        val owner = read { owner() }
        when {
            read { meta(MetaKey.MODE) } == MODE_GUEST -> {
                skipPublish()
                WriteResult.Saved(Unit)
            }

            owner?.moving == true && !evenIfMoveUnfinished -> {
                skipPublish()
                WriteResult.Gone
            }

            !hasValidRecoveryState() -> WriteResult.Failed(OpenProblem.Corrupt)

            else -> {
                performStartGuest(clock = parts.clock, idGenerator = parts.newId, stepHooks = parts.steps)
                sessions.forgetEnd()
                markReload()
                WriteResult.Saved(Unit)
            }
        }
    }

    /** Removes what is on the phone, for a reason the person gave on a screen. */
    suspend fun wipe(reason: WipeReason): WriteResult<Unit> = change {
        verifyWipeAllowed(reason)
        wipeFor(reason)
        sessions.forgetEnd()
        WriteResult.Saved(Unit)
    }

    /**
     * Puts [session], just made by a log-in, to use. The same account keeps what is on the phone;
     * for another one, and for a guest, the phone is emptied first.
     */
    suspend fun enter(session: StoredSession, user: UserWire): LogInResult = change(session) {
        val owner = read { owner() }
        val same = owner != null && session.belongsTo(owner)
        if (owner != null && owner.moving && !same) return@change LogInResult.UnfinishedMove(owner.email)
        if (!sessions.save(session)) return@change NOT_SAVED
        parts.steps.afterSessionSaved()
        if (same) {
            bumpEpoch()
            tx { writeIdentity(session, user) }
        } else {
            val guest = read { meta(MetaKey.MODE) } == MODE_GUEST
            val reason = if (guest) WipeReason.USE_ONLY_MY_ACCOUNT else WipeReason.OTHER_ACCOUNT
            wipeFor(reason) { writeIdentity(session, user) }
        }
        LogInResult.LoggedIn
    }

    /**
     * Sends a guest's data on its way into the account of [session]. From this one transaction on the
     * phone knows which account the move is for, so it goes on after any stop (04c §2.2).
     */
    suspend fun move(session: StoredSession, user: UserWire): LogInResult = change(session) {
        check(read { meta(MetaKey.MODE) } == MODE_GUEST) { "Only a guest's data moves into an account" }
        if (!sessions.save(session)) return@change NOT_SAVED
        parts.steps.afterSessionSaved()
        bumpEpoch()
        tx {
            guestMove.prepare(parts.clock.millis())
            meta.set(MetaKey.GUEST_MOVE, META_TRUE_ONE)
            for (key in listOf(MetaKey.CURSOR, MetaKey.DATABASE_ID, MetaKey.FRESH_START)) meta.remove(key)
            writeIdentity(session, user)
        }
        parts.steps.afterMovePrepared()
        LogInResult.Moving
    }

    /** Someone made an account on this phone; a guest's data will follow once they log in to it. */
    suspend fun signedUp(server: String, email: String) {
        gate.tryTurn {
            if (meta.get(MetaKey.MODE) == MODE_GUEST) {
                meta.set(MetaKey.SERVER_URL, server)
                meta.set(MetaKey.GUEST_PENDING_EMAIL, email)
            } else {
                meta.set(MetaKey.WELCOME_SEEN, META_TRUE_ONE)
            }
        }
    }

    /** Logs out and empties the phone. Null when it was done, else the address of an unfinished move (C14). */
    suspend fun signOut(evenIfMoveUnfinished: Boolean): String? {
        var unfinished: String? = null
        change {
            val owner = read { owner() }
            if (sessions.current == null) {
                skipPublish()
            } else if (owner?.moving == true && !evenIfMoveUnfinished) {
                skipPublish()
                unfinished = owner.email
            } else {
                engine.stop()
                wipeFor(WipeReason.LOG_OUT, endSession = { sessions.end(null) })
            }
            WriteResult.Saved(Unit)
        }
        return unfinished
    }

    /**
     * The server doesn't accept [session] any more. Every row stays, because some may not have been
     * sent, unless the account itself is gone (stage-e-sync.md §5).
     */
    suspend fun refused(session: StoredSession, accountDeleted: Boolean) {
        change {
            // Somebody logged in again meanwhile: the refusal was about the sign-in before.
            if (sessions.current != session) {
                skipPublish()
                return@change WriteResult.Saved(Unit)
            }
            if (accountDeleted) {
                accountGone(SessionEnd.ACCOUNT_DELETED)
            } else {
                val moving = read { owner() }?.moving == true
                engine.stop()
                bumpEpoch()
                sessions.end(if (moving) SessionEnd.FINISH_MOVE else SessionEnd.SIGNED_OUT)
                tx { meta.set(MetaKey.WELCOME_SEEN, META_TRUE_ONE) }
                markMetaChanged()
            }
            WriteResult.Saved(Unit)
        }
    }

    /** The person deleted the account of [session] from this phone. */
    suspend fun deletedHere(session: StoredSession) {
        change {
            if (sessions.current == session) accountGone(SessionEnd.DELETED_HERE) else skipPublish()
            WriteResult.Saved(Unit)
        }
    }

    /** What the server says about the account of [session] now. */
    suspend fun remember(session: StoredSession, user: UserWire) {
        gate.tryTurn { if (sessions.current == session) writePerson(user) }
    }

    private suspend fun ExclusiveTurn.accountGone(why: SessionEnd) {
        engine.stop()
        if (read { owner() }?.moving != true) {
            wipeFor(WipeReason.ACCOUNT_DELETED, endSession = { sessions.end(why) })
            return
        }
        // What the guest had never reached the account, so it stays, and the phone is a guest's again.
        // The sign-in goes last: stopped in between, the phone already knows it is a guest's.
        bumpEpoch()
        tx {
            sync.dropConfirmed()
            for (key in OF_AN_ACCOUNT) meta.remove(key)
            meta.set(MetaKey.MODE, MODE_GUEST)
            val main = reads.journals().firstOrNull { it.isMain }
                ?: buildMainJournal(parts.clock, parts.newId).also { journals.put(journal = it, dirty = true) }
            guestMove.moveOrphansTo(main.id, parts.clock.millis())
        }
        sessions.end(why)
        markReload()
    }

    private suspend fun ExclusiveTurn.wipeFor(
        reason: WipeReason,
        endSession: suspend () -> Unit = {},
        then: WriteTx.() -> Unit = {},
    ) {
        performWipe(reason = reason, stepHooks = parts.steps, endSession = endSession) {
            // Nobody who has used the app sees the first start again.
            if (reason != WipeReason.DELETE_GUEST_DATA) meta.set(MetaKey.WELCOME_SEEN, META_TRUE_ONE)
            then()
        }
        parts.cleanUp()
        markReload()
    }

    /** A log-in: its [block] says what came of it, and the sign-in is used only when it went well. */
    private suspend fun change(session: StoredSession, block: suspend ExclusiveTurn.() -> LogInResult): LogInResult {
        var outcome: LogInResult = LogInResult.Failed(Problem("Couldn't save. Try again."))
        change {
            val result = block()
            if (result == LogInResult.LoggedIn || result == LogInResult.Moving) {
                val first = read { meta(MetaKey.DATABASE_ID) } == null
                sessions.use(session)
                markMetaChanged()
                engine.start(firstDownload = first)
            } else {
                skipPublish()
            }
            outcome = result
            WriteResult.Saved(Unit)
        }
        return outcome
    }

    // Once begun, closing the screen that asked doesn't stop it half-way.
    private suspend fun change(block: suspend ExclusiveTurn.() -> WriteResult<Unit>): WriteResult<Unit> =
        withContext(NonCancellable) {
            val result = when (val done = gate.tryExclusive(block)) {
                is GateResult.Ok -> done.value
                is GateResult.Failed -> WriteResult.Failed(done.problem)
            }
            if (result is WriteResult.Failed) parts.onBroken(result.problem)
            result
        }

    private companion object {
        val NOT_SAVED = LogInResult.Failed(Problem("Couldn't save your sign-in on this phone. Try again."))

        /** What an account leaves in `meta`. */
        val OF_AN_ACCOUNT = listOf(
            MetaKey.USER_ID,
            MetaKey.USER_EMAIL,
            MetaKey.USER_NAME,
            MetaKey.SIGN_IN_EMAILS,
            MetaKey.DATABASE_ID,
            MetaKey.CURSOR,
            MetaKey.INITIAL_SYNC,
            MetaKey.FRESH_START,
            MetaKey.GUEST_MOVE,
        )
    }
}

/** Whose data this is from now on, all of it in one transaction (04c §1.3). */
internal fun WriteTx.writeIdentity(session: StoredSession, user: UserWire) {
    meta.set(MetaKey.WELCOME_SEEN, META_TRUE_ONE)
    meta.remove(MetaKey.MODE)
    meta.remove(MetaKey.GUEST_PENDING_EMAIL)
    meta.set(MetaKey.SERVER_URL, session.server)
    writePerson(user)
    if (meta.get(MetaKey.DATABASE_ID) == null) meta.set(MetaKey.INITIAL_SYNC, META_TRUE_ONE)
}

internal fun WriteTx.writePerson(user: UserWire) {
    meta.set(MetaKey.USER_ID, user.id.toString())
    meta.set(MetaKey.USER_EMAIL, user.email)
    meta.set(MetaKey.USER_NAME, user.displayName)
    val emails = user.signInEmails ?: return
    meta.set(MetaKey.SIGN_IN_EMAILS, if (emails) META_ON else META_OFF)
}
