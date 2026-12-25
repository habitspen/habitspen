package com.habitspen.core.testing

import com.habitspen.core.model.foldCase
import com.habitspen.core.syncprotocol.SyncReply
import com.habitspen.core.syncprotocol.SyncRequest
import com.habitspen.core.syncprotocol.SyncTable
import com.habitspen.core.syncprotocol.UserWire
import com.habitspen.core.syncprotocol.WireJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.io.IOException

private const val OK = 200
private const val ACCEPTED = 202
private const val NO_CONTENT = 204
private const val BAD_REQUEST = 400
private const val UNAUTHORIZED = 401
private const val FORBIDDEN = 403
private const val NOT_FOUND = 404
private const val CONFLICT = 409

/** An answer written by a test. */
public data class FakeAnswer(
    /** The HTTP status. */
    val status: Int,
    /** Its body. */
    val body: String = "",
    /** Seconds in `Retry-After`. */
    val retryAfter: Int? = null,
)

/** Which request is answered how, in place of the network. */
internal class FakeRoutes(private val server: FakeServer) : Interceptor {
    class FakeSession(val email: String, val device: String)

    private val sessions = LinkedHashMap<String, FakeSession>()
    private val sync = FakeSync(server)
    private val lists = mapOf(
        "GET /habits" to SyncTable.HABITS,
        "GET /categories" to SyncTable.ROUTINES,
        "GET /groups" to SyncTable.GROUPS,
        "GET /journals" to SyncTable.JOURNALS,
        "GET /journal/prompts" to SyncTable.JOURNAL_PROMPTS,
    )

    fun endSessions(email: String) {
        sessions.values.removeAll { it.email == email }
    }

    fun sessionCount(email: String): Int = sessions.values.count { it.email == email }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val body = Buffer().also { request.body?.writeTo(it) }.readUtf8()
        val seen = FakeRequest(
            number = server.requests.size,
            asked = request.method + " " + request.url.encodedPath.removePrefix("/api"),
            token = request.header("Authorization")?.removePrefix("Bearer "),
            body = body,
        )
        server.saw(seen)
        val fate = server.fate(seen)
        if (!server.online || fate == Fate.LOST_ON_THE_WAY) throw IOException("no connection")
        val answer = server.answerInstead(seen) ?: route(seen, request.url)
        if (fate == Fate.ANSWER_LOST) throw IOException("connection reset")
        return response(request, answer)
    }

    private fun response(request: Request, answer: FakeAnswer): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(answer.status)
        .message("")
        .apply { answer.retryAfter?.let { header(name = "Retry-After", value = "$it") } }
        .body(answer.body.toResponseBody("application/json".toMediaType()))
        .build()

    private fun route(request: FakeRequest, url: HttpUrl): FakeAnswer = when (request.asked) {
        "GET /auth/features" -> FakeAnswer(OK, """{"signup": true, "email": true}""")
        "POST /auth/signup" -> signUp(fields(request))
        "POST /auth/login" -> logIn(fields(request))
        else -> withAccount(request) { account -> signedIn(request, url, account) }
    }

    private fun signedIn(request: FakeRequest, url: HttpUrl, account: FakeAccount): FakeAnswer = when (request.asked) {
        "POST /sync" -> {
            val asked = WireJson.reading.decodeFromString(SyncRequest.serializer(), request.body)
            FakeAnswer(OK, WireJson.writing.encodeToString(SyncReply.serializer(), sync.answer(account, asked)))
        }

        "POST /auth/logout" -> {
            sessions.remove(request.token)
            FakeAnswer(NO_CONTENT)
        }

        "GET /auth/me" -> user(account)

        "PATCH /auth/me" -> {
            val fields = fields(request)
            fields["display_name"]?.let { account.name = (it as JsonPrimitive).content }
            fields["sign_in_emails"]?.let { account.signInEmails = (it as JsonPrimitive).booleanOrNull == true }
            user(account)
        }

        "POST /auth/password" -> withPassword(account, fields(request), "current_password") {
            account.password = text(fields(request), "new_password")
            FakeAnswer(NO_CONTENT)
        }

        "POST /auth/email" -> withPassword(account, fields(request), "password") {
            FakeAnswer(OK, """{"detail": "Check your new address."}""")
        }

        "POST /auth/delete" -> withPassword(account, fields(request), "password") {
            server.deleteAccount(account.email)
            FakeAnswer(NO_CONTENT)
        }

        "POST /import" -> {
            server.imports++
            FakeAnswer(OK, """{"imported": {}}""")
        }

        "GET /journal" -> journal(url, account)

        else -> lists[request.asked]?.let { FakeAnswer(OK, JsonArray(account.rows(it).map(::jsonOf)).toString()) }
            ?: settingsRoute(request, url, account)
            ?: refuse(NOT_FOUND, "Not found")
    }

    private fun signUp(fields: JsonObject): FakeAnswer {
        val email = text(fields, "email")
        if (server.accounts[email]?.confirmed == true) {
            return refuse(CONFLICT, "An account with this email already exists.", code = "email_taken")
        }
        val journal = (fields["main_journal_id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val account = server.addAccount(email = email, password = text(fields, "password"), mainJournalId = journal)
        account.name = text(fields, "display_name")
        account.confirmed = false
        return FakeAnswer(ACCEPTED, """{"detail": "Check your email: we sent you a link to confirm your address."}""")
    }

    private fun logIn(fields: JsonObject): FakeAnswer {
        val account = server.accounts[text(fields, "email").foldCase()]
        if (account == null || account.password != text(fields, "password")) {
            return refuse(UNAUTHORIZED, "Incorrect email or password")
        }
        if (!account.confirmed) {
            return refuse(FORBIDDEN, "Confirm your email address first.", code = "email_unverified")
        }
        val token = "token-${server.requests.size}"
        sessions[token] = FakeSession(email = account.email, device = text(fields, "device_id"))
        val answer = buildJsonObject {
            put(key = "token", value = token)
            put("user", WireJson.reading.parseToJsonElement(user(account).body))
        }
        return FakeAnswer(OK, answer.toString())
    }

    private fun withAccount(request: FakeRequest, answer: (FakeAccount) -> FakeAnswer): FakeAnswer {
        val session = sessions[request.token] ?: return refuse(UNAUTHORIZED, "Not signed in")
        val account = server.accounts[session.email]
            ?: return refuse(UNAUTHORIZED, "This account was deleted.", code = "account_deleted")
        return answer(account)
    }

    private fun withPassword(
        account: FakeAccount,
        fields: JsonObject,
        field: String,
        answer: () -> FakeAnswer,
    ): FakeAnswer = if (text(fields, field) == account.password) answer() else refuse(BAD_REQUEST, "Wrong password")

    private fun user(account: FakeAccount): FakeAnswer {
        val user = UserWire(
            id = account.id,
            email = account.email,
            displayName = account.name,
            signInEmails = account.signInEmails,
        )
        return FakeAnswer(OK, WireJson.writing.encodeToString(UserWire.serializer(), user))
    }

    private fun journal(url: HttpUrl, account: FakeAccount): FakeAnswer {
        val days = url.queryParameter("start").orEmpty()..(url.queryParameter("end") ?: "9999")
        val offset = url.queryParameter("offset")?.toInt() ?: 0
        val all = account.journalEntries.filter { it.day in days }.sortedByDescending { it.day }
        val page = all.drop(offset).take(url.queryParameter("limit")?.toInt() ?: 50)
        val answer = buildJsonObject {
            put("items", JsonArray(page.map(::jsonOf)))
            put("total", all.size)
            put("has_more", offset + page.size < all.size)
        }
        return FakeAnswer(OK, answer.toString())
    }

    private fun refuse(status: Int, detail: String, code: String? = null): FakeAnswer = FakeAnswer(
        status,
        buildJsonObject {
            put(key = "detail", value = detail)
            if (code != null) put(key = "code", value = code)
        }.toString(),
    )

    private fun fields(request: FakeRequest): JsonObject =
        WireJson.reading.parseToJsonElement(request.body) as JsonObject

    private fun text(fields: JsonObject, name: String): String = (fields[name] as? JsonPrimitive)?.content.orEmpty()
}
