package com.habitspen.core.data

import com.habitspen.core.syncprotocol.ActivityWire
import com.habitspen.core.syncprotocol.AiPermission
import com.habitspen.core.syncprotocol.ConnectionWire
import com.habitspen.core.syncprotocol.DeviceWire
import com.habitspen.core.syncprotocol.PermissionsWire
import java.time.Instant

/** A device that is signed in to the account. */
public data class SignedInDevice(
    /** The sign-in's ID, for signing it out. */
    val id: String,
    /** Its name. */
    val name: String,
    /** `android`, `web` or `other`. */
    val platform: String,
    /** When it was last here. */
    val lastUsedAt: Instant,
    /** True for this phone. */
    val isThisPhone: Boolean,
)

/** Something that happened in the account. */
public data class AccountEvent(
    /** Its number. */
    val id: Long,
    /** When. */
    val at: Instant,
    /** What kind of thing, for its icon. */
    val kind: String,
    /** The server's words for it. */
    val title: String,
    /** The device it came from, may be empty. */
    val device: String,
    /** The address it came from, may be empty. */
    val ip: String,
    /** True when this phone did it. */
    val isThisPhone: Boolean,
)

/** A page of Recent activity, newest first. */
public data class AccountEvents(
    /** What happened. */
    val items: List<AccountEvent>,
    /** Whether there is more. */
    val hasMore: Boolean,
)

/** One thing an AI may be allowed. */
public enum class AiRight(internal val wire: AiPermission) {
    /** Log habits. */
    LOG_HABITS(AiPermission.LOG_HABITS),

    /** Make and change habits. */
    WRITE_HABITS(AiPermission.WRITE_HABITS),

    /** Read the journal. */
    READ_JOURNAL(AiPermission.READ_JOURNAL),

    /** Write into the journal. */
    WRITE_JOURNAL(AiPermission.WRITE_JOURNAL),

    /** Archive habits. */
    ARCHIVE_HABITS(AiPermission.ARCHIVE_HABITS),
}

/** An app or access key that is connected to the account. */
public data class AiConnection(
    /** Its ID. */
    val id: String,
    /** True for an app that signed in, false for an access key. */
    val isApp: Boolean,
    /** Its name. */
    val name: String,
    /** The first letters of its key, may be empty. */
    val keyStart: String,
    /** What it may do. */
    val rights: Set<AiRight>,
    /** When it was made. */
    val createdAt: Instant,
    /** When it was last here, or null. */
    val lastUsedAt: Instant?,
)

/** Everything that is connected to the account. */
public data class AiConnections(
    /** The address an AI is given. */
    val serverUrl: String,
    /** How many there may be. */
    val limit: Int,
    /** What is connected. */
    val items: List<AiConnection>,
)

/** A new access key. The server shows its secret this once. */
public class NewAiKey internal constructor(
    /** The key in the list. */
    public val connection: AiConnection,
    /** The key itself. */
    public val secret: String,
)

internal fun DeviceWire.toDevice(): SignedInDevice = SignedInDevice(
    id = id,
    name = deviceName,
    platform = platform,
    lastUsedAt = Instant.ofEpochMilli(lastUsedAt),
    isThisPhone = current,
)

internal fun ActivityWire.toEvent(): AccountEvent = AccountEvent(
    id = id,
    at = Instant.ofEpochMilli(at),
    kind = kind,
    title = title,
    device = device,
    ip = ip,
    isThisPhone = current,
)

internal fun ConnectionWire.toConnection(): AiConnection = AiConnection(
    id = id,
    isApp = kind == "oauth",
    name = name,
    keyStart = tokenPrefix,
    rights = permissions.toRights(),
    createdAt = Instant.ofEpochMilli(createdAt),
    lastUsedAt = lastUsedAt?.let(Instant::ofEpochMilli),
)

private fun PermissionsWire.toRights(): Set<AiRight> = buildSet {
    if (canLogHabits) add(AiRight.LOG_HABITS)
    if (canWriteHabits) add(AiRight.WRITE_HABITS)
    if (canReadJournal) add(AiRight.READ_JOURNAL)
    if (canWriteJournal) add(AiRight.WRITE_JOURNAL)
    if (canArchiveHabits) add(AiRight.ARCHIVE_HABITS)
}

internal fun Set<AiRight>.toWire(): PermissionsWire = PermissionsWire(
    canLogHabits = AiRight.LOG_HABITS in this,
    canWriteHabits = AiRight.WRITE_HABITS in this,
    canReadJournal = AiRight.READ_JOURNAL in this,
    canWriteJournal = AiRight.WRITE_JOURNAL in this,
    canArchiveHabits = AiRight.ARCHIVE_HABITS in this,
)
