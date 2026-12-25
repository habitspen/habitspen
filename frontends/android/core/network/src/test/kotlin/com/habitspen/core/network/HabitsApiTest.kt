package com.habitspen.core.network

import com.habitspen.core.syncprotocol.AiPermission
import com.habitspen.core.syncprotocol.LogInBody
import com.habitspen.core.syncprotocol.PermissionsWire
import com.habitspen.core.syncprotocol.ServerFeatures
import com.habitspen.core.syncprotocol.SignUpBody
import com.habitspen.core.syncprotocol.SyncRequest
import com.habitspen.core.syncprotocol.SyncRows
import com.habitspen.core.syncprotocol.WireJson
import kotlinx.serialization.json.JsonElement
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val USER = """{"id": 1, "email": "a@example.com"}"""
private const val CONNECTION = """{"id": "c1", "created_at": 5}"""
private const val SYNC_REPLY = """{"cursor": 7, "database": {"id": "d"}}"""

/** Each function's address, headers and body (SY-06, stage-e-sync.md §1). */
public class HabitsApiTest {

    private class Case(
        val asked: String,
        val body: String?,
        val withToken: Boolean,
        val answer: String,
        val call: suspend (ApiBench) -> ApiResult<*>,
    )

    private fun open(asked: String, body: String?, answer: String = "{}", call: suspend (ApiBench) -> ApiResult<*>) =
        Case(asked, body, withToken = false, answer, call)

    private fun signedIn(
        asked: String,
        body: String? = null,
        answer: String = "{}",
        call: suspend (ApiBench) -> ApiResult<*>,
    ) = Case(asked, body, withToken = true, answer, call)

    private val gettingIn = listOf(
        open("GET /api/auth/features", body = null) { it.api.auth.features(it.server) },
        open(
            asked = "POST /api/auth/login",
            body = """{"email": "a@example.com", "password": "pw", "device_name": "Android phone",
                "device_id": "phone_1", "platform": "android"}""",
            answer = """{"token": "t", "user": $USER}""",
        ) {
            it.api.auth.logIn(
                it.server,
                LogInBody(email = "a@example.com", password = "pw", deviceName = "Android phone", deviceId = "phone_1"),
            )
        },
        open(
            asked = "POST /api/auth/login",
            body = """{"email": "a@example.com", "password": "pw", "device_name": "Android phone",
                "platform": "android"}""",
            answer = """{"token": "t", "user": $USER}""",
        ) {
            it.api.auth.logIn(
                it.server,
                LogInBody(email = "a@example.com", password = "pw", deviceName = "Android phone"),
            )
        },
        open(
            asked = "POST /api/auth/signup",
            body = """{"email": "a@example.com", "password": "pw", "display_name": "", "main_journal_id": "j1"}""",
        ) {
            it.api.auth.signUp(
                it.server,
                SignUpBody(email = "a@example.com", password = "pw", displayName = "", mainJournalId = "j1"),
            )
        },
        open(
            asked = "POST /api/auth/signup",
            body = """{"email": "a@example.com", "password": "pw", "display_name": "Robin"}""",
        ) {
            it.api.auth.signUp(
                it.server,
                SignUpBody(email = "a@example.com", password = "pw", displayName = "Robin"),
            )
        },
        open(asked = "POST /api/auth/verify/resend", body = """{"email": "a@example.com"}""") {
            it.api.auth.resend(server = it.server, email = "a@example.com")
        },
        open(asked = "POST /api/auth/password/forgot", body = """{"email": "a@example.com"}""") {
            it.api.auth.forgot(server = it.server, email = "a@example.com")
        },
        open(
            asked = "POST /api/auth/password/code",
            body = """{"email": "a@example.com", "code": "123456"}""",
            answer = """{"token": "ticket", "email": "a@example.com"}""",
        ) { it.api.auth.checkCode(server = it.server, email = "a@example.com", code = "123456") },
        open(asked = "POST /api/auth/password/reset", body = """{"token": "ticket", "new_password": "new"}""") {
            it.api.auth.reset(server = it.server, ticket = "ticket", newPassword = "new")
        },
        signedIn("POST /api/auth/logout") { it.api.auth.logOut(it.session) },
    )

    private val account = listOf(
        signedIn("GET /api/auth/me", answer = USER) { it.api.account.me(it.session) },
        signedIn(asked = "PATCH /api/auth/me", body = """{"display_name": "Robin"}""", answer = USER) {
            it.api.account.rename(it.session, "Robin")
        },
        signedIn(asked = "PATCH /api/auth/me", body = """{"sign_in_emails": true}""", answer = USER) {
            it.api.account.signInEmails(it.session, on = true)
        },
        signedIn(asked = "POST /api/auth/password", body = """{"current_password": "old", "new_password": "new"}""") {
            it.api.account.changePassword(it.session, current = "old", new = "new")
        },
        signedIn(asked = "POST /api/auth/email", body = """{"new_email": "b@example.com", "password": "pw"}""") {
            it.api.account.changeEmail(it.session, newEmail = "b@example.com", password = "pw")
        },
        signedIn(
            asked = "POST /api/auth/delete",
            body = """{"password": "pw"}""",
        ) { it.api.account.delete(it.session, "pw") },
        signedIn("GET /api/auth/sessions", answer = "[]") { it.api.account.devices(it.session) },
        signedIn("DELETE /api/auth/sessions/s1") { it.api.account.signOutDevice(it.session, "s1") },
        signedIn("POST /api/auth/sessions/revoke-others") { it.api.account.signOutOthers(it.session) },
        signedIn("GET /api/auth/activity?offset=20&limit=10", answer = """{"items": []}""") {
            it.api.account.activity(it.session, offset = 20, limit = 10)
        },
        signedIn("GET /api/mcp/connections") { it.api.ai.connections(it.session) },
        signedIn(
            asked = "POST /api/mcp/keys",
            body = """{"name": "Desk", "permissions": {"can_log_habits": true, "can_write_habits": true,
                "can_read_journal": false, "can_write_journal": false, "can_archive_habits": false}}""",
            answer = """{"connection": $CONNECTION, "secret": "s"}""",
        ) { it.api.ai.createKey(it.session, "Desk", PermissionsWire()) },
        signedIn(
            asked = "PATCH /api/mcp/connections/c1",
            body = """{"can_read_journal": false}""",
            answer = CONNECTION,
        ) {
            it.api.ai.setPermission(it.session, "c1", AiPermission.READ_JOURNAL, on = false)
        },
        signedIn("DELETE /api/mcp/connections/c1") { it.api.ai.revoke(it.session, "c1") },
    )

    private val syncing = listOf(
        signedIn(
            asked = "POST /api/sync",
            body = """{"cursor": 5, "changes": {"categories": [], "groups": [], "habits": [], "entries": [],
                "day_notes": [], "journals": [], "journal_prompts": [], "journal_entries": []},
                "today": "2026-12-25"}""",
            answer = SYNC_REPLY,
        ) { it.api.sync.sync(it.session, SyncRequest(cursor = 5, changes = SyncRows(), today = "2026-12-25")) },
        signedIn("GET /api/habits", answer = "[]") { it.api.sync.habits(it.session) },
        signedIn("GET /api/categories", answer = "[]") { it.api.sync.routines(it.session) },
        signedIn("GET /api/groups", answer = "[]") { it.api.sync.groups(it.session) },
        signedIn("GET /api/journals", answer = "[]") { it.api.sync.journals(it.session) },
        signedIn("GET /api/journal/prompts", answer = "[]") { it.api.sync.prompts(it.session) },
        signedIn("GET /api/journal?offset=0&limit=1", answer = """{"items": [], "total": 0}""") {
            it.api.sync.journalPage(it.session, start = null, end = null, offset = 0, limit = 1)
        },
        signedIn(
            asked = "GET /api/journal?start=2026-12-01&end=2026-12-25&offset=200&limit=200",
            answer = """{"items": [], "total": 0}""",
        ) { it.api.sync.journalPage(it.session, start = "2026-12-01", end = "2026-12-25", offset = 200, limit = 200) },
    )

    @Test
    public fun `every request goes where today's app sends it, with the same headers and body`() = withBench { bench ->
        for (case in gettingIn + account + syncing) {
            bench.answer(body = case.answer)
            val result = case.call(bench)
            assertTrue(result is ApiResult.Ok, "${case.asked}: $result")

            val request = bench.web.takeRequest()
            assertEquals(expected = case.asked, actual = "${request.method} ${request.target}")
            assertEquals(expected = "application/json", actual = request.headers["Accept"], message = case.asked)
            assertEquals(expected = CLIENT_NAME, actual = request.headers["X-Habits-Client"], message = case.asked)
            val token = if (case.withToken) "Bearer secret-token" else null
            assertEquals(expected = token, actual = request.headers["Authorization"], message = case.asked)
            val sent = request.body?.utf8().orEmpty()
            if (case.body == null) {
                assertEquals(expected = "", actual = sent, message = case.asked)
            } else {
                assertEquals(
                    expected = "application/json",
                    actual = request.headers["Content-Type"],
                    message = case.asked,
                )
                assertEquals(expected = json(case.body), actual = json(sent), message = case.asked)
            }
        }
    }

    @Test
    public fun `an import sends the file as it is`() = withBench { bench ->
        val file = Files.createTempFile("habitspen-import-", ".json").toFile()
        try {
            file.writeText("""{"mode": "merge"}""")
            bench.answer(status = 200)

            val outcome = bench.api.imports.import(bench.session, file)

            assertEquals(expected = ApiResult.Ok(Unit), actual = outcome.result)
            assertTrue(outcome.sent)
            val request = bench.web.takeRequest()
            assertEquals(expected = "POST /api/import", actual = "${request.method} ${request.target}")
            assertEquals(expected = """{"mode": "merge"}""", actual = request.body?.utf8())
        } finally {
            file.delete()
        }
    }

    @Test
    public fun `an import that never found the server was not sent`() = withBench { bench ->
        val file = Files.createTempFile("habitspen-import-", ".json").toFile()
        try {
            bench.web.close()
            val outcome = bench.api.imports.import(bench.session, file)

            assertTrue(failureOf(outcome.result) is ApiFailure.Offline)
            assertFalse(outcome.sent)
        } finally {
            file.delete()
        }
    }

    @Test
    public fun `sentences of the server come back, and Done without one`() = withBench { bench ->
        bench.answer(status = 202, body = """{"detail": "Check your email."}""")
        bench.answer(status = 200, body = "{}")
        bench.answer(status = 200, body = "OK")

        val said = List(3) { bench.api.auth.forgot(server = bench.server, email = "a@example.com") }

        assertEquals(expected = listOf("Check your email.", "Done.", "Done.").map { ApiResult.Ok(it) }, actual = said)
    }

    @Test
    public fun `a page that isn't a Habits Pen server offers nothing, and nobody is logged in`() = withBench { bench ->
        bench.answer(body = "<html>Hello</html>")
        assertEquals(expected = ApiResult.Ok(ServerFeatures()), actual = bench.api.auth.features(bench.server))

        bench.answer(body = """{"user": $USER}""")
        val logIn = bench.api.auth.logIn(
            bench.server,
            LogInBody(email = "a@example.com", password = "pw", deviceName = "Android phone"),
        )
        assertEquals(
            expected = "This address doesn't look like a Habits Pen server.",
            actual = failureOf(logIn).message,
        )
    }

    @Test
    public fun `an answer without a body is enough where nothing is expected`() = withBench { bench ->
        bench.answer(status = 204, body = "")

        assertEquals(expected = ApiResult.Ok(Unit), actual = bench.api.auth.logOut(bench.session))
        assertNull(bench.web.takeRequest().headers["Content-Type"])
    }

    private fun json(text: String): JsonElement = WireJson.reading.parseToJsonElement(text)
}
