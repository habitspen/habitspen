package com.habitspen.core.model

import java.util.Objects

private const val HTTPS = "https://"
private const val SCHEME_MARK = "://"
private const val SLASH = "/"
private const val API_PATH = "/api"

/**
 * A sign-in with the server and account it belongs to (ADR 0008). A token is never kept or used
 * without them, so it can't reach another server or another account's data.
 */
public class StoredSession(
    /** The server's address, as [normalizeServerAddress] gives it. */
    public val server: String,
    /** The account's number on that server. */
    public val userId: Long,
    /** The server's secret for this phone. */
    public val token: String,
) {
    override fun equals(other: Any?): Boolean = other is StoredSession &&
        server == other.server && userId == other.userId && token == other.token

    override fun hashCode(): Int = Objects.hash(server, userId, token)

    /** Never shows the token, wherever it ends up. */
    override fun toString(): String = "StoredSession"
}

/**
 * Tidies a typed server address (Flutter `ApiClient.normalizeUrl`): outer spaces, slashes at the end
 * and one `/api` go, and `https://` is put in front when nothing is.
 */
public fun normalizeServerAddress(typed: String): String {
    var address = typed.trimWhiteSpace()
    while (address.endsWith(SLASH)) address = address.removeSuffix(SLASH)
    address = address.removeSuffix(API_PATH)
    return if (address.isEmpty() || SCHEME_MARK in address) address else HTTPS + address
}
