package com.habitspen.core.network

import com.habitspen.core.model.StoredSession
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Only the debug build may use plain http, and only it can (SY-06, AC-03). */
public class HttpsOnlyTest {

    private val words = "Use a server address that starts with https://."

    @Test
    public fun `a release build refuses http and sends nothing`() = withBench(
        ApiBench(allowPlainHttp = false),
    ) { bench ->
        assertEquals(expected = ApiFailure.NotHttps(words), actual = failureOf(bench.api.sync.habits(bench.session)))
        val shouting = StoredSession(
            server = bench.server.replace(oldValue = "http", newValue = "HTTP"),
            userId = 1,
            token = "t",
        )
        assertEquals(expected = ApiFailure.NotHttps(words), actual = failureOf(bench.api.sync.habits(shouting)))
        assertEquals(expected = 0, actual = bench.web.requestCount)
    }

    @Test
    public fun `its client refuses http by itself too`() {
        // As if the check in front of it were gone.
        val bench = ApiBench(allowPlainHttp = true, client = HabitsApi.httpClient(allowPlainHttp = false))
        withBench(bench) {
            assertEquals(expected = ApiFailure.NotHttps(words), actual = failureOf(it.api.sync.habits(it.session)))
            assertEquals(expected = 0, actual = it.web.requestCount)
        }
    }

    @Test
    public fun `an address that isn't one is told, and nothing is sent`() = runTest {
        var made = 0
        val client = lazy {
            made++
            HabitsApi.httpClient(allowPlainHttp = false)
        }
        val api = HabitsApi(client, CLIENT_NAME, allowPlainHttp = false, StandardTestDispatcher(testScheduler))

        for (address in listOf("ftp://example.com", "https://exa mple.com", "https://a:99999")) {
            val failure = failureOf(api.auth.features(address))
            assertEquals(
                expected = ApiFailure.BadAddress("That server address doesn't look right."),
                actual = failure,
                message = address,
            )
        }
        assertEquals(expected = 0, actual = made)
    }

    @Test
    public fun `the client is made at the first request, away from the caller's thread`() = runTest {
        var madeOn = ""
        val client = lazy {
            madeOn = Thread.currentThread().name
            HabitsApi.httpClient(allowPlainHttp = true)
        }
        ApiBench().use { bench ->
            val api = HabitsApi(client, CLIENT_NAME, allowPlainHttp = true, bench.io)
            assertEquals(expected = "", actual = madeOn)
            bench.answer()
            api.auth.features(bench.server)
        }

        assertTrue(madeOn.startsWith("DefaultDispatcher"), madeOn)
    }
}
