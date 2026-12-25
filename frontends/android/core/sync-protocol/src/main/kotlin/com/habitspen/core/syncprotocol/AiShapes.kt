package com.habitspen.core.syncprotocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a connected AI may do. */
@Serializable
public data class PermissionsWire(
    /** Log habits. */
    @SerialName("can_log_habits") val canLogHabits: Boolean = true,
    /** Make and change habits. */
    @SerialName("can_write_habits") val canWriteHabits: Boolean = true,
    /** Read the journal. */
    @SerialName("can_read_journal") val canReadJournal: Boolean = false,
    /** Write into the journal. */
    @SerialName("can_write_journal") val canWriteJournal: Boolean = false,
    /** Archive habits. */
    @SerialName("can_archive_habits") val canArchiveHabits: Boolean = false,
)

/** One thing an AI may be allowed. */
public enum class AiPermission(
    /** Its name on the wire. */
    public val wire: String,
) {
    /** Log habits. */
    LOG_HABITS("can_log_habits"),

    /** Make and change habits. */
    WRITE_HABITS("can_write_habits"),

    /** Read the journal. */
    READ_JOURNAL("can_read_journal"),

    /** Write into the journal. */
    WRITE_JOURNAL("can_write_journal"),

    /** Archive habits. */
    ARCHIVE_HABITS("can_archive_habits"),
}

/** An app or access key that is connected to the account. */
@Serializable
public data class ConnectionWire(
    /** Its ID. */
    val id: String,
    /** `oauth` or `key`. */
    val kind: String = "key",
    /** Its name. */
    val name: String = "",
    /** The app's own ID, for `oauth`. */
    @SerialName("client_id") val clientId: String? = null,
    /** The first letters of its key. */
    @SerialName("token_prefix") val tokenPrefix: String = "",
    /** What it may do. */
    val permissions: PermissionsWire = PermissionsWire(),
    /** When it was made, in UTC milliseconds. */
    @SerialName("created_at") val createdAt: Long,
    /** When it was last here. */
    @SerialName("last_used_at") val lastUsedAt: Long? = null,
    /** From which address. */
    @SerialName("last_ip") val lastIp: String = "",
    /** When it ends by itself. */
    @SerialName("expires_at") val expiresAt: Long? = null,
)

/** What `GET /mcp/connections` answers. */
@Serializable
public data class ConnectionsReply(
    /** The address an AI is given. */
    @SerialName("server_url") val serverUrl: String = "https://web.habitspen.com/mcp",
    /** How many there may be. */
    @SerialName("max_connections") val maxConnections: Int = 20,
    /** What is connected. */
    val connections: List<ConnectionWire> = emptyList(),
)

/** What `POST /mcp/keys` is sent. */
@Serializable
public class NewKeyBody(
    /** The key's name. */
    public val name: String,
    /** What it may do. */
    public val permissions: PermissionsWire,
)

/** A new access key. The server shows its secret this once. */
@Serializable
public class NewKeyReply(
    /** The key in the list. */
    public val connection: ConnectionWire,
    /** The key itself. */
    public val secret: String,
)
