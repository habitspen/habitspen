package com.habitspen.app

import com.habitspen.app.notyet.SampleLoader
import com.habitspen.core.data.StoreState
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val SAMPLE = """{"format":"habits-pen-backup","version":2,"habits":[{""" +
    """"id":"00000000-0000-4000-8000-000000000001","name":"Read","kind":"check","start_date":"2026-12-01",""" +
    """"schedule":[{"start":"2026-12-01","weekdays":127}],"updated_at":1790000000000}]}"""

/** **Load sample data** restores the file the way a picked backup is restored. */
public class SampleLoaderTest {

    @Test
    public fun `the sample file is restored, and one that can't be is said`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MutableClock(date = LocalDate.of(2026, 12, 23), time = LocalTime.NOON)
        val folder = Files.createTempDirectory("habitspen-sample-").toFile()
        TempHabitStore.create(clock = clock, dispatcher = dispatcher).use { temp ->
            val store = temp.store
            store.open()
            advanceUntilIdle()
            store.startGuest()
            val file = File(folder, "sample-backup.json")
            val loader = SampleLoader(store, dispatcher) { file }

            assertFalse(loader.load())
            file.writeText("[]")
            assertFalse(loader.load())
            file.writeText(SAMPLE)
            assertTrue(loader.load())
            assertEquals("Read", assertIs<StoreState.Ready>(store.state.value).snapshot.habits.single().name)
        }
        folder.deleteRecursively()
    }
}
