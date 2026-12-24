package com.habitspen.feature.journal.writer

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.domain.limits.MAX_ENTRY_BODY
import com.habitspen.feature.journal.journaling
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** What the writer keeps for Android (NFR-03). */
class WriterDraftSizeTest {

    @BeforeTest
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
    }

    /** NFR-03. */
    @Test
    fun `the longest entry fits in what Android keeps for a screen`() = runTest {
        journaling(this) {
            val saved = SavedStateHandle()
            send(writer(saved = saved), WriterEvent.Body("é".repeat(MAX_ENTRY_BODY)))

            val kept = saved.keys().sumOf { key -> (saved.get<String>(key)?.length ?: 0) }

            // A string is two bytes a unit in the bundle; Android allows about 1 MB for everything.
            assertTrue(kept * 2 < 512 * 1024, "kept $kept units")
        }
    }
}
