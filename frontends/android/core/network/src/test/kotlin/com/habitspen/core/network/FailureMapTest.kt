package com.habitspen.core.network

import mockwebserver3.MockResponse
import mockwebserver3.SocketEffect
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.UnknownHostException
import java.net.UnknownServiceException
import javax.net.ssl.SSLHandshakeException
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val UNREACHABLE = "Can't reach the server. Check your connection."
private const val NOT_OURS = "This address doesn't look like a Habits Pen server."

/** Each row of stage-e-sync.md §2: what went wrong, and the words for it (SY-05). */
public class FailureMapTest {

    private fun failure(status: Int, body: String = "", retryAfter: String? = null) =
        FailureMap.of(status, body, retryAfter)

    @Test
    public fun `the server's own words win, whatever the status`() {
        for (status in listOf(400, 401, 404, 409, 413, 422, 426, 429, 500, 503)) {
            assertEquals(
                expected = "In words.",
                actual = failure(status, """{"detail": "In words."}""").message,
                message = "$status",
            )
        }
    }

    @Test
    public fun `without words each status has today's`() {
        val expected = mapOf(
            400 to "Something went wrong (400).",
            401 to "Something went wrong (401).",
            404 to NOT_OURS,
            413 to "That request is too large.",
            429 to "Too many requests. Wait a moment and try again.",
            500 to "The server had a problem. Try again.",
            502 to "The server had a problem. Try again.",
        )
        for ((status, words) in expected) {
            for (body in listOf(
                "",
                "{}",
                "[]",
                "<html>Bad gateway</html>",
                """{"detail": []}""",
                """{"detail": 5}""",
            )) {
                assertEquals(expected = words, actual = failure(status, body).message, message = "$status with '$body'")
            }
        }
    }

    @Test
    public fun `several mistakes become one line`() {
        val body = """{"detail": [{"loc": ["a"], "msg": "Too long"}, {"msg": "Not a day"}, "Odd"]}"""

        assertEquals(
            expected = ApiFailure.Refused(status = 422, message = "Too long; Not a day; Odd", code = null),
            actual = failure(422, body),
        )
    }

    @Test
    public fun `each status is its own kind of failure`() {
        val gone = failure(401, """{"detail": "Gone.", "code": "account_deleted"}""")
        assertEquals(
            expected = ApiFailure.Unauthorized("Gone.", accountDeleted = true, code = "account_deleted"),
            actual = gone,
        )
        assertEquals(
            expected = ApiFailure.Unauthorized("Not signed in", accountDeleted = false, code = null),
            actual = failure(401, """{"detail": "Not signed in", "code": 5}"""),
        )
        assertEquals(
            expected = ApiFailure.UpdateRequired("Update.", code = null),
            actual = failure(426, """{"detail": "Update."}"""),
        )
        assertEquals(
            expected = ApiFailure.UpdateRequired("Update.", code = "app_outdated"),
            actual = failure(400, """{"detail": "Update.", "code": "app_outdated"}"""),
        )
        assertTrue(failure(503) is ApiFailure.Server)
        assertTrue(failure(302, """{"detail": "Elsewhere"}""") is ApiFailure.BadReply)
        val weak = failure(400, """{"detail": "Too easy.", "code": "weak_password"}""")
        assertEquals(
            expected = ApiFailure.Refused(status = 400, message = "Too easy.", code = "weak_password"),
            actual = weak,
        )
    }

    @Test
    public fun `the wait after too many requests is the server's, if it gave one`() {
        val waits = mapOf("40" to 40.seconds, "0" to 0.seconds, "-3" to null, "soon" to null, null to null)
        for ((header, wait) in waits) {
            assertEquals(
                expected = wait,
                actual = (failure(429, retryAfter = header) as ApiFailure.RateLimited).retryAfter,
                message = header.orEmpty(),
            )
        }
    }

    @Test
    public fun `each way of not getting an answer has its words`() {
        assertEquals(expected = ApiFailure.Offline(UNREACHABLE), actual = FailureMap.of(UnknownHostException("x")))
        assertEquals(expected = ApiFailure.Offline(UNREACHABLE), actual = FailureMap.of(IOException("reset")))
        val insecure = "Couldn't make a secure connection to the server."
        assertEquals(expected = ApiFailure.Offline(insecure), actual = FailureMap.of(SSLHandshakeException("no")))
        assertTrue(FailureMap.of(UnknownServiceException("CLEARTEXT")) is ApiFailure.NotHttps)
    }

    @Test
    public fun `an answer cut off, one that isn't JSON and none at all`() = withBench { bench ->
        bench.web.enqueue(
            MockResponse.Builder().body(
                "[" + " ".repeat(50_000),
            ).onResponseBody(SocketEffect.ShutdownConnection).build(),
        )
        assertEquals(expected = UNREACHABLE, actual = failureOf(bench.api.sync.habits(bench.session)).message)

        bench.answer(body = "<html>")
        assertEquals(expected = NOT_OURS, actual = failureOf(bench.api.sync.habits(bench.session)).message)

        bench.web.close()
        assertEquals(expected = UNREACHABLE, actual = failureOf(bench.api.sync.habits(bench.session)).message)
    }

    @Test
    public fun `the wait comes from the answer's header`() = withBench { bench ->
        bench.answer(429, """{"detail": "Slow down."}""", "Retry-After" to "12")

        assertEquals(
            expected = ApiFailure.RateLimited("Slow down.", 12.seconds, null),
            actual = failureOf(bench.api.sync.habits(bench.session)),
        )
    }

    @Test
    public fun `a server that doesn't answer in time`() {
        val short = ApiTimes(normal = 200.milliseconds, large = 200.milliseconds, logOut = 200.milliseconds)
        withBench(ApiBench(times = short)) { bench ->
            // Nothing is queued: the server takes the request and stays silent.
            val failure = failureOf(bench.api.sync.habits(bench.session))

            assertEquals(expected = ApiFailure.Timeout("The server took too long to answer."), actual = failure)
        }
    }
}
