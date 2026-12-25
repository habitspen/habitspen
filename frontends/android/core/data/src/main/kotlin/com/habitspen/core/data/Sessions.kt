package com.habitspen.core.data

import com.habitspen.core.database.ExclusiveTurn
import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.SnapshotReads
import com.habitspen.core.model.StoredSession

/**
 * The one sign-in in use. It only changes inside an exclusive turn, together with the epoch, so a
 * write turn that compares both can't mix two accounts (04c §1 and §4.4).
 */
internal class Sessions(private val kept: SessionStore) {
    @Volatile
    var current: StoredSession? = null
        private set

    @Volatile
    var ended: SessionEnd? = null
        private set

    suspend fun deviceId(): String = kept.deviceId()

    suspend fun save(session: StoredSession): Boolean = kept.save(session)

    fun use(session: StoredSession) {
        current = session
        ended = null
    }

    suspend fun end(why: SessionEnd?) {
        current = null
        ended = why
        kept.clear()
    }

    /** What the screens were told is no longer news. */
    fun forgetEnd() {
        ended = null
    }

    /** Decides at every open whose sign-in this is; one that isn't this data's is dropped (04c §1.2). */
    suspend fun recover(turn: ExclusiveTurn) {
        val stored = kept.read()
        val owner = turn.read { owner() }
        current = null
        ended = null
        when {
            owner == null -> if (stored != null) kept.clear()

            stored != null && stored.belongsTo(owner) -> current = stored

            else -> {
                if (stored != null) end(SessionEnd.SIGNED_OUT)
                if (owner.moving) ended = SessionEnd.FINISH_MOVE
            }
        }
    }
}

/** The account the phone's data belongs to. */
internal class Owner(val server: String, val userId: String, val email: String, val moving: Boolean)

/** Null for a guest's phone and an empty one. */
internal fun SnapshotReads.owner(): Owner? {
    val userId = meta(MetaKey.USER_ID)
    val server = meta(MetaKey.SERVER_URL)
    return if (meta(MetaKey.MODE) == MODE_GUEST || userId == null || server == null) {
        null
    } else {
        Owner(
            server = server,
            userId = userId,
            email = meta(MetaKey.USER_EMAIL).orEmpty(),
            moving = meta(MetaKey.GUEST_MOVE) != null,
        )
    }
}

internal fun StoredSession.belongsTo(owner: Owner): Boolean =
    server == owner.server && userId.toString() == owner.userId
