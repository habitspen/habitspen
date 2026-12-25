package com.habitspen.core.testing

import com.habitspen.core.data.MemorySessionStore
import com.habitspen.core.data.ServerAccess
import com.habitspen.core.network.HabitsApi
import kotlinx.coroutines.CoroutineDispatcher

/** For a store that must not ask any server: a request makes the test fail (GU-01). */
public fun noServer(dispatcher: CoroutineDispatcher): ServerAccess = ServerAccess(
    api = HabitsApi(
        client = lazy { error("This test doesn't expect a request") },
        clientName = "android/5.0.0",
        allowPlainHttp = false,
        io = dispatcher,
    ),
    sessions = MemorySessionStore(),
)
