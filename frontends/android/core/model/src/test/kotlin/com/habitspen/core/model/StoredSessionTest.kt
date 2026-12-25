package com.habitspen.core.model

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Typed server addresses as Flutter tidies them (AC-03), and what a session shows of itself (SY-06). */
public class StoredSessionTest {

    @Test
    public fun `a typed address becomes the one requests go to`() {
        val cases = mapOf(
            "https://web.habitspen.com" to "https://web.habitspen.com",
            "  web.habitspen.com  " to "https://web.habitspen.com",
            "habits.example.com///" to "https://habits.example.com",
            "https://habits.example.com/api" to "https://habits.example.com",
            "https://habits.example.com/api/" to "https://habits.example.com",
            "https://habits.example.com/api/api" to "https://habits.example.com/api",
            "http://192.168.1.4:8000" to "http://192.168.1.4:8000",
            "example.com/habits" to "https://example.com/habits",
            "" to "",
            "  / " to "",
        )
        for ((typed, tidy) in cases) {
            assertEquals(
                expected = tidy,
                actual = normalizeServerAddress(typed),
                message = "of '$typed'",
            )
        }
    }

    @Test
    public fun `a session never shows its token`() {
        val session = StoredSession(server = "https://a.example", userId = 7, token = "very-secret")

        assertEquals(expected = "StoredSession", actual = session.toString())
    }

    @Test
    public fun `sessions are the same only with the same server, account and token`() {
        val session = StoredSession(server = "https://a.example", userId = 7, token = "t")

        assertEquals(expected = StoredSession(server = "https://a.example", userId = 7, token = "t"), actual = session)
        assertEquals(expected = StoredSession("https://a.example", 7, "t").hashCode(), actual = session.hashCode())
        assertNotEquals(
            illegal = StoredSession(server = "https://b.example", userId = 7, token = "t"),
            actual = session,
        )
        assertNotEquals(
            illegal = StoredSession(server = "https://a.example", userId = 8, token = "t"),
            actual = session,
        )
        assertNotEquals(
            illegal = StoredSession(server = "https://a.example", userId = 7, token = "u"),
            actual = session,
        )
    }
}
