package com.habitspen.core.network

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A token never follows a redirect to another server (SY-06, ADR 0008). */
public class NoRedirectTest {

    @Test
    public fun `a redirect ends the request`() = withBench { bench ->
        ApiBench().use { other ->
            for (status in listOf(301, 302, 303, 307, 308)) {
                bench.answer(status, "", "Location" to "${other.server}/api/habits")

                assertTrue(failureOf(bench.api.sync.habits(bench.session)) is ApiFailure.BadReply, "$status")
            }
            assertEquals(expected = 0, actual = other.web.requestCount)
        }
    }
}
