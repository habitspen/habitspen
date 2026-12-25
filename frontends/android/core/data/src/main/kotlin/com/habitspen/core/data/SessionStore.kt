package com.habitspen.core.data

import com.habitspen.core.model.StoredSession
import java.util.UUID

/** Where the sign-in is kept, apart from `habits.db` (04 §6, ADR 0008). */
public interface SessionStore {
    /** The kept sign-in, or null when there is none or it can't be read. */
    public suspend fun read(): StoredSession?

    /** Keeps [session]. False when it couldn't be saved, or doesn't read back as it was. */
    public suspend fun save(session: StoredSession): Boolean

    /** Removes the sign-in. */
    public suspend fun clear()

    /** This phone's own ID. It outlives every sign-out. */
    public suspend fun deviceId(): String
}

/** A [SessionStore] that forgets when the app closes: for tests, and until the lasting one is built (E4). */
public class MemorySessionStore : SessionStore {
    private val device = UUID.randomUUID().toString()

    @Volatile
    private var kept: StoredSession? = null

    override suspend fun read(): StoredSession? = kept

    override suspend fun save(session: StoredSession): Boolean {
        kept = session
        return true
    }

    override suspend fun clear() {
        kept = null
    }

    override suspend fun deviceId(): String = device
}
