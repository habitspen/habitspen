package com.habitspen.core.network

import com.habitspen.core.model.StoredSession
import com.habitspen.core.syncprotocol.WireJson
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.okio.decodeFromBufferedSource
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.coroutines.executeAsync
import okio.BufferedSink
import okio.BufferedSource
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val HTTP_PREFIX = "http://"

/** The most of a refusal that is read: a proxy's error page may be any size. */
private const val MAX_REFUSAL_BYTES = 256L * 1024L

internal val JSON_TYPE: MediaType = "application/json".toMediaType()

/** How long a request may take in all. */
internal data class ApiTimes(
    val normal: Duration = 20.seconds,
    /** A full page of rows, or a whole import. */
    val large: Duration = 60.seconds,
    /** Logging out: the phone doesn't wait for it. */
    val logOut: Duration = 4.seconds,
)

/** Where a request goes, and as whom. */
internal class Target(val server: String, val token: String?) {
    constructor(session: StoredSession) : this(server = session.server, token = session.token)
}

/** Sends one request and turns whatever happens into an [ApiResult]. Every part of [HabitsApi] uses it. */
internal class ApiCalls(
    private val client: Lazy<OkHttpClient>,
    private val clientName: String,
    private val allowPlainHttp: Boolean,
    private val io: CoroutineDispatcher,
    val times: ApiTimes,
) {
    suspend fun <T> send(
        to: Target,
        ask: Ask,
        reply: DeserializationStrategy<T>,
        within: Duration = times.normal,
    ): ApiResult<T> = exchange(to, ask, within) { source -> decode(reply, source) }

    /** For requests whose answer says nothing more than that it was done. */
    suspend fun sendOnly(to: Target, ask: Ask, within: Duration = times.normal): ApiResult<Unit> =
        exchange(to, ask, within) { }

    /** For requests that answer with a sentence about what happens next (Flutter `_detail`). */
    suspend fun sentence(to: Target, ask: Ask): ApiResult<String> = exchange(to, ask, times.normal) { source ->
        FailureMap.detailOf(source.readUtf8()) ?: "Done."
    }

    // Reason: reading a stream is still marked experimental; the alternative holds the whole text too (ADR 0003).
    @OptIn(ExperimentalSerializationApi::class)
    private fun <T> decode(reply: DeserializationStrategy<T>, source: BufferedSource): T =
        WireJson.reading.decodeFromBufferedSource(reply, source)

    private suspend fun <T> exchange(
        to: Target,
        ask: Ask,
        within: Duration,
        read: (BufferedSource) -> T,
    ): ApiResult<T> {
        val address = to.server + "/api" + ask.path
        val url = address.toHttpUrlOrNull()
        val refusal = when {
            address.startsWith(HTTP_PREFIX, ignoreCase = true) && !allowPlainHttp -> FailureMap.notHttps
            url == null -> FailureMap.badAddress
            else -> null
        }
        if (refusal != null || url == null) return ApiResult.Failed(refusal ?: FailureMap.badAddress)
        val request = Request.Builder()
            .url(url)
            .method(ask.method, ask.body)
            .header(name = "Accept", value = "application/json")
            // Lets the server tell an app that is too old to update.
            .header(name = "X-Habits-Client", value = clientName)
        if (to.token != null) request.header(name = "Authorization", value = "Bearer ${to.token}")
        // Off the caller's thread from here on: the first request also makes the client.
        return withContext(io) {
            // The server may have closed a quiet connection, and OkHttp looks only after 10 seconds. It
            // repeats a request that got lost there, but not one that may arrive only once: that gets a new one.
            if (ask.body?.isOneShot() == true) client.value.connectionPool.evictAll()
            val call = client.value.newCall(request.build())
            call.timeout().timeout(within.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            answerOf(call, read)
        }
    }

    // Reason: executeAsync is OkHttp's own suspending call (ADR 0003 rule 2), not yet marked stable.
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun <T> answerOf(call: Call, read: (BufferedSource) -> T): ApiResult<T> = try {
        call.executeAsync().use { response -> cancelling(call) { resultOf(response, read) } }
    } catch (error: IOException) {
        ApiResult.Failed(FailureMap.of(error))
    } catch (_: SerializationException) {
        ApiResult.Failed(FailureMap.badReply)
    }

    private fun <T> resultOf(response: Response, read: (BufferedSource) -> T): ApiResult<T> {
        val source = response.body.source()
        if (response.isSuccessful) return ApiResult.Ok(read(source))
        source.request(MAX_REFUSAL_BYTES)
        val body = source.buffer.readUtf8(minOf(a = source.buffer.size, b = MAX_REFUSAL_BYTES))
        return ApiResult.Failed(FailureMap.of(response.code, body, response.header("Retry-After")))
    }

    /** Reading an answer waits on the connection, so cancelling has to close that. */
    private suspend fun <T> cancelling(call: Call, block: () -> T): T = coroutineScope {
        val guard = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        val result = block()
        guard.cancel()
        result
    }
}

/** One request: what is asked of the server. */
internal class Ask(val method: String, val path: String, val body: RequestBody? = null) {
    companion object {
        fun get(path: String): Ask = Ask(method = "GET", path = path)

        fun delete(path: String): Ask = Ask(method = "DELETE", path = path)

        /** A request without anything in it. */
        fun post(path: String): Ask = Ask(method = "POST", path = path, body = JsonBody(ByteArray(0), type = null))

        fun <T> post(path: String, serializer: KSerializer<T>, body: T): Ask =
            Ask(method = "POST", path = path, body = jsonBody(serializer, body))

        /** For the one request that does no harm when it arrives twice: every row keeps its ID. */
        fun <T> repeatablePost(path: String, serializer: KSerializer<T>, body: T): Ask =
            Ask(method = "POST", path = path, body = jsonBody(serializer, body, repeatable = true))

        fun <T> patch(path: String, serializer: KSerializer<T>, body: T): Ask =
            Ask(method = "PATCH", path = path, body = jsonBody(serializer, body))

        private fun <T> jsonBody(serializer: KSerializer<T>, body: T, repeatable: Boolean = false): RequestBody =
            JsonBody(WireJson.writing.encodeToString(serializer, body).encodeToByteArray(), JSON_TYPE, repeatable)
    }
}

/**
 * A request's JSON. Unless it is [repeatable], OkHttp may not send it again by itself after a
 * connection broke, because a second sign-up or access key isn't the same as one.
 */
private class JsonBody(
    private val bytes: ByteArray,
    private val type: MediaType?,
    private val repeatable: Boolean = false,
) : RequestBody() {
    override fun contentType(): MediaType? = type

    override fun contentLength(): Long = bytes.size.toLong()

    override fun isOneShot(): Boolean = !repeatable

    override fun writeTo(sink: BufferedSink) {
        sink.write(bytes)
    }
}
