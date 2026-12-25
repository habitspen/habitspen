package com.habitspen.core.data

import com.habitspen.core.testing.checkSessionStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

/** The store until Stage E4 brings Android's encrypted one, against the same contract. */
public class SessionStoreTest {

    @Test
    public fun `the sign-in kept in memory`() = runTest { checkSessionStore(MemorySessionStore()) }
}
