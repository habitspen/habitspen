package com.habitspen.core.testing

import com.habitspen.core.data.MemorySessionStore
import com.habitspen.core.data.ServerAccess
import com.habitspen.core.data.SessionStore
import kotlinx.coroutines.CoroutineDispatcher

/** How a store reaches this server, for a module that doesn't see the network layer. */
public fun FakeServer.access(io: CoroutineDispatcher, sessions: SessionStore = MemorySessionStore()): ServerAccess =
    ServerAccess(api = api(io), sessions = sessions)
