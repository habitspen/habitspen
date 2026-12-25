package com.habitspen.core.network

import com.habitspen.core.syncprotocol.WireJson
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownServiceException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlin.time.Duration.Companion.seconds

private const val STATUS_UNAUTHORIZED = 401
private const val STATUS_NOT_FOUND = 404
private const val STATUS_TOO_LARGE = 413
private const val STATUS_UPDATE_REQUIRED = 426
private const val STATUS_TOO_MANY = 429
private const val FIRST_REFUSAL = 400
private const val FIRST_SERVER_ERROR = 500

/** What each failure means, in one place (stage-e-sync.md §2, Flutter `_send` and `_describe`). */
internal object FailureMap {
    const val ACCOUNT_DELETED: String = "account_deleted"
    const val APP_OUTDATED: String = "app_outdated"

    val notHttps: ApiFailure = ApiFailure.NotHttps("Use a server address that starts with https://.")
    val badAddress: ApiFailure = ApiFailure.BadAddress("That server address doesn't look right.")
    val badReply: ApiFailure = ApiFailure.BadReply("This address doesn't look like a Habits Pen server.")

    /** No answer came. */
    fun of(error: IOException): ApiFailure = when (error) {
        is InterruptedIOException -> ApiFailure.Timeout("The server took too long to answer.")

        is SSLHandshakeException, is SSLPeerUnverifiedException ->
            ApiFailure.Offline("Couldn't make a secure connection to the server.")

        is UnknownServiceException -> notHttps

        else -> ApiFailure.Offline("Can't reach the server. Check your connection.")
    }

    /** An answer with [status] that isn't a success. */
    fun of(status: Int, body: String, retryAfter: String?): ApiFailure {
        // A redirect is never followed: the token would go along (ADR 0008).
        if (status < FIRST_REFUSAL) return badReply
        val answer = parse(body) as? JsonObject
        val message = describe(answer?.get("detail"), status)
        val code = (answer?.get("code") as? JsonPrimitive)?.takeIf { it.isString }?.content
        return when {
            status == STATUS_UNAUTHORIZED ->
                ApiFailure.Unauthorized(message = message, accountDeleted = code == ACCOUNT_DELETED, code = code)

            status == STATUS_UPDATE_REQUIRED || code == APP_OUTDATED ->
                ApiFailure.UpdateRequired(message = message, code = code)

            status == STATUS_TOO_MANY -> ApiFailure.RateLimited(
                message = message,
                retryAfter = retryAfter?.toLongOrNull()?.takeIf { it >= 0 }?.seconds,
                code = code,
            )

            status >= FIRST_SERVER_ERROR -> ApiFailure.Server(status = status, message = message, code = code)

            else -> ApiFailure.Refused(status = status, message = message, code = code)
        }
    }

    /** The `detail` of an answer, if it has one in words. */
    fun detailOf(body: String): String? =
        ((parse(body) as? JsonObject)?.get("detail") as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** The server's own words win, whatever the status. */
    private fun describe(detail: JsonElement?, status: Int): String = when {
        detail is JsonPrimitive && detail.isString -> detail.content
        detail is JsonArray && detail.isNotEmpty() -> detail.joinToString(separator = "; ", transform = ::lineOf)
        status >= FIRST_SERVER_ERROR -> "The server had a problem. Try again."
        status == STATUS_TOO_MANY -> "Too many requests. Wait a moment and try again."
        status == STATUS_TOO_LARGE -> "That request is too large."
        status == STATUS_NOT_FOUND -> badReply.message
        else -> "Something went wrong ($status)."
    }

    /** One line of a list of mistakes, `{loc, msg}`. */
    private fun lineOf(mistake: JsonElement): String = when (mistake) {
        is JsonObject -> mistake["msg"]?.let(::textOf).orEmpty()
        is JsonArray, is JsonPrimitive -> textOf(mistake)
    }

    private fun textOf(element: JsonElement): String = when (element) {
        is JsonNull -> ""
        is JsonPrimitive -> element.content
        is JsonArray, is JsonObject -> element.toString()
    }

    /** Null for what isn't JSON, such as a proxy's error page. */
    private fun parse(body: String): JsonElement? = try {
        WireJson.reading.parseToJsonElement(body)
    } catch (_: SerializationException) {
        null
    }
}
