package com.habitspen.core.testing

import com.habitspen.core.data.MemorySessionStore
import com.habitspen.core.data.ServerAccess
import com.habitspen.core.data.SessionStore
import kotlinx.coroutines.CoroutineDispatcher

/**
 * What a store needs to talk to this server. A screen's tests don't see the network's own types, so
 * they can't put it together themselves.
 */
public fun FakeServer.access(io: CoroutineDispatcher, sessions: SessionStore = MemorySessionStore()): ServerAccess =
    ServerAccess(api = api(io), sessions = sessions)

/** The names of the account's habits, in the order the server took them. */
public fun FakeAccount.habitNames(): List<String> = habits.map { it.name }
