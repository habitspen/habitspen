package com.habitspen.core.network

import com.habitspen.core.syncprotocol.LogInBody
import mockwebserver3.MockResponse
import mockwebserver3.SocketEffect
import org.junit.jupiter.api.Test
import kotlin.test.assertTrue

/**
 * A server may close a quiet connection at any moment; our own does so after 5 seconds. A request
 * that OkHttp can't repeat by itself must not be lost on it (AC-02).
 */
public class ClosedConnectionTest {

    @Test
    public fun `logging in works after the server closed the connection`() = withBench { bench ->
        bench.web.enqueue(
            MockResponse.Builder().body("{}").onResponseEnd(SocketEffect.ShutdownConnection).build(),
        )
        assertTrue(bench.api.auth.features(bench.server) is ApiResult.Ok)

        bench.answer(status = 401, body = """{"detail": "Wrong email or password."}""")
        val body = LogInBody(email = "a@example.com", password = "wrong", deviceName = "Phone", deviceId = "d")
        val failure = failureOf(bench.api.auth.logIn(bench.server, body))

        assertTrue(failure is ApiFailure.Unauthorized, "$failure")
    }
}
