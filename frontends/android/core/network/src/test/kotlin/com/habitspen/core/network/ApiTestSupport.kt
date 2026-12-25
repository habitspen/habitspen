package com.habitspen.core.network

import com.habitspen.core.model.StoredSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient

internal const val CLIENT_NAME = "android/5.0.0"

/** A server on this PC that answers what a test tells it, and an API that may use plain http. */
internal class ApiBench(
    allowPlainHttp: Boolean = true,
    times: ApiTimes = ApiTimes(),
    val io: CoroutineDispatcher = Dispatchers.IO,
    client: OkHttpClient = HabitsApi.httpClient(allowPlainHttp),
) : AutoCloseable {
    val web = MockWebServer().apply { start() }
    val server: String = "http://127.0.0.1:${web.port}"
    val session = StoredSession(server = server, userId = 1, token = "secret-token")
    val api = HabitsApi(ApiCalls(lazyOf(client), CLIENT_NAME, allowPlainHttp, io, times))

    fun answer(status: Int = 200, body: String = "{}", vararg headers: Pair<String, String>) {
        val response = MockResponse.Builder().code(status).body(body)
        for ((name, value) in headers) response.addHeader(name, value)
        web.enqueue(response.build())
    }

    override fun close() = web.close()
}

/** Runs [test] with a server that is closed afterwards. Requests are real, so nothing here waits on virtual time. */
internal fun withBench(bench: ApiBench = ApiBench(), test: suspend CoroutineScope.(ApiBench) -> Unit) =
    runTest { bench.use { test(it) } }

internal fun failureOf(result: ApiResult<*>): ApiFailure = when (result) {
    is ApiResult.Failed -> result.failure
    is ApiResult.Ok -> throw AssertionError("Expected a failure, got $result")
}
