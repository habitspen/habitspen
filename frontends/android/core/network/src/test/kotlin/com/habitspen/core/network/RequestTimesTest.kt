package com.habitspen.core.network

import com.habitspen.core.syncprotocol.SyncRequest
import com.habitspen.core.syncprotocol.SyncRows
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

/** How long each request may take, on which thread it is read, and that it can be called off. */
public class RequestTimesTest {

    @Test
    public fun `20 seconds, 60 for sync and import, 4 for logging out`() {
        val allowed = ArrayList<Long>()
        val client = HabitsApi.httpClient(allowPlainHttp = true).newBuilder().addInterceptor { chain ->
            allowed += TimeUnit.NANOSECONDS.toSeconds(chain.call().timeout().timeoutNanos())
            chain.proceed(chain.request())
        }.build()
        val file = Files.createTempFile("habitspen-import-", ".json").toFile()
        withBench(ApiBench(client = client)) { bench ->
            repeat(4) { bench.answer() }

            bench.api.auth.features(bench.server)
            bench.api.sync.sync(bench.session, SyncRequest(cursor = 0, changes = SyncRows(), today = "2026-12-25"))
            bench.api.imports.import(bench.session, file)
            bench.api.auth.logOut(bench.session)

            assertEquals(expected = listOf(20L, 60L, 60L, 4L), actual = allowed)
        }
        file.delete()
    }

    @Test
    public fun `an answer is read on io, never on the caller's thread`() = runTest {
        val io = StandardTestDispatcher(testScheduler, name = "io")
        ApiBench().use { bench ->
            bench.answer(body = """{"items": [], "total": 0}""")
            var caller = ""
            withContext(io) {
                caller = Thread.currentThread().name
                val page = bench.api.sync.journalPage(bench.session, start = null, end = null, offset = 0, limit = 1)
                assertTrue(page is ApiResult.Ok)
            }
            assertFalse(caller.startsWith("DefaultDispatcher"), caller)
        }
    }

    /** The answer takes 16 minutes and the app would wait for an hour: only calling it off ends this in time. */
    @Test
    public fun `a request that is called off in the middle of its answer ends at once`() = withBench(
        ApiBench(times = ApiTimes(normal = 1.hours, large = 1.hours)),
    ) { bench ->
        bench.web.enqueue(
            MockResponse.Builder()
                .body("[" + "1,".repeat(500_000) + "1]")
                .throttleBody(bytesPerPeriod = 1_024, period = 1, unit = TimeUnit.SECONDS)
                .build(),
        )
        val request = launch(bench.io, start = CoroutineStart.UNDISPATCHED) {
            bench.api.sync.habits(bench.session)
        }
        withContext(bench.io) { bench.web.takeRequest() }

        request.cancelAndJoin()

        assertTrue(request.isCancelled)
    }
}
