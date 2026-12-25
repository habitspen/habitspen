package com.habitspen.core.network

import kotlinx.coroutines.CoroutineDispatcher
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import kotlin.time.Duration
import kotlin.time.toJavaDuration

/**
 * Everything the app asks a Habits Pen server (ADR 0003, ADR 0013), in five parts by subject.
 *
 * There is no address or token to set: a request gets both from the one session it is made with
 * (ADR 0008). Nothing about a request is logged.
 */
public class HabitsApi internal constructor(calls: ApiCalls) {
    /**
     * Makes the one instance of the process.
     *
     * @param client made at the first request, so a guest's phone never makes one.
     * @param clientName `android/<version>`, sent with every request.
     * @param allowPlainHttp true in the debug build only, for a server on the PC.
     */
    public constructor(
        client: Lazy<OkHttpClient>,
        clientName: String,
        allowPlainHttp: Boolean,
        io: CoroutineDispatcher,
    ) : this(ApiCalls(client, clientName, allowPlainHttp, io, ApiTimes()))

    /** Logging in and out, signing up, new passwords. */
    public val auth: AuthApi = AuthApi(calls)

    /** The account, its devices and what happened in it. */
    public val account: AccountApi = AccountApi(calls)

    /** AI connections and access keys. */
    public val ai: AiApi = AiApi(calls)

    /** Sync, and what the check for room reads. */
    public val sync: SyncApi = SyncApi(calls)

    /** Importing a file into the account. */
    public val imports: ImportApi = ImportApi(calls)

    /** Making the HTTP client. */
    public companion object {
        /** One client for the process: one pool of connections, HTTP/2, and no redirects. */
        public fun httpClient(allowPlainHttp: Boolean): OkHttpClient = httpClient(allowPlainHttp, ApiTimes().normal)

        internal fun httpClient(allowPlainHttp: Boolean, connectWithin: Duration): OkHttpClient {
            val secure = listOf(ConnectionSpec.MODERN_TLS)
            return OkHttpClient.Builder()
                .connectionSpecs(if (allowPlainHttp) secure + ConnectionSpec.CLEARTEXT else secure)
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(connectWithin.toJavaDuration())
                // The whole request has one limit (`ApiTimes`), as today's app does it.
                .readTimeout(Duration.ZERO.toJavaDuration())
                .writeTimeout(Duration.ZERO.toJavaDuration())
                .build()
        }
    }
}
