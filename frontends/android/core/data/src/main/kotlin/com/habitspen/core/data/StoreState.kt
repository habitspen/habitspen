package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.ThemeId
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

internal const val MODE_GUEST: String = "guest"
internal const val META_TRUE_ONE: String = "1"
internal const val META_ON: String = "on"
internal const val META_OFF: String = "off"

/**
 * Current lifecycle state of [HabitStore] (02 §5.2, stage-a.md §2.4).
 */
public sealed interface StoreState {
    /** The database is being opened and the first [Snapshot] is loading. */
    public data object Opening : StoreState

    /** Opening `habits.db` failed; the existing file was left untouched (04 §5.3). */
    public data class CannotOpen(
        /** Classified reason why opening failed. */
        val problem: OpenProblem,
    ) : StoreState

    /** Database is open and [snapshot] holds the latest consistent view of all data. */
    public data class Ready(
        /** Current immutable snapshot. */
        val snapshot: Snapshot,
    ) : StoreState
}

/**
 * How this phone is currently used (stage-a.md §2.3).
 */
public enum class Mode {
    /** Not yet in guest mode or signed in. */
    SIGNED_OUT,

    /** Local-only guest mode; nothing is uploaded to a server. */
    GUEST,

    /** An account's phone, which syncs. */
    SIGNED_IN,
}

/**
 * Per-device appearance and feedback preferences stored in `meta` (04 §3.1, §8.1).
 */
public data class Appearance(
    /** Active theme. */
    val theme: ThemeId = ThemeId.LIGHT,
    /** Active accent colour. */
    val accent: AccentId = AccentId.ORANGE,
    /** Whether perfect-day celebrations play (default true). */
    val celebrations: Boolean = true,
    /** Whether reduced motion is forced in-app (default false). */
    val reduceMotion: Boolean = false,
    /** Whether haptic ticks are enabled (default true). */
    val haptics: Boolean = true,
)

/**
 * Typed snapshot of the observable `meta` settings (04 §3.1, §8.1, 04c §5).
 */
public data class StoreMeta(
    /** Current phone mode. */
    val mode: Mode = Mode.SIGNED_OUT,
    /** Device-local appearance and feedback preferences. */
    val appearance: Appearance = Appearance(),
    /** Whether the first-install welcome flow has been passed. */
    val welcomeSeen: Boolean = false,
    /** Whether App Lock is enabled on this device. */
    val appLockEnabled: Boolean = false,
    /** Whether Today's Completed section is folded. */
    val todayCompletedFolded: Boolean = false,
    /** Group IDs whose headings are folded on Today. */
    val todayFoldedGroups: Set<GroupId> = emptySet(),
    /** Group IDs whose headings are folded on Tiles. */
    val tilesFoldedGroups: Set<GroupId> = emptySet(),
    /** Last opened journal ID, if any. */
    val lastJournalId: JournalId? = null,
    /** The speed this phone was found to scroll evenly at, if it can't keep up with its screen. */
    val scrollLimit: String? = null,
    /** Account ID if associated with a server account. */
    val userId: String? = null,
    /** Account email if associated with a server account. */
    val userEmail: String? = null,
    /** Account display name if associated with a server account. */
    val userName: String? = null,
    /** Normalized server URL if configured. */
    val server: String? = null,
    /** Whether a new sign-in is told by email; null until the server said it. */
    val signInEmails: Boolean? = null,
    /** Email address for an unconfirmed guest sign-up, if any. */
    val guestPendingEmail: String? = null,
    /** Why the phone isn't signed in any more, until the next log-in. Not kept when the app closes. */
    val sessionEnded: SessionEnd? = null,
)

/** What the settings on disk don't say: whether there is a sign-in, and why the last one ended. */
internal class SignIn(val isThere: Boolean, val ended: SessionEnd?)

/**
 * Diagnostics collected while loading [Snapshot] from `habits.db` (04 §4).
 */
public data class StoreDiagnostics(
    /** Count of live database rows skipped because a required date column was invalid. */
    val skippedRows: Int = 0,
)

internal fun parseStoreMeta(raw: Map<String, String>, signIn: SignIn): StoreMeta {
    val mode = when {
        raw[MetaKey.MODE.wire] == MODE_GUEST -> Mode.GUEST
        signIn.isThere -> Mode.SIGNED_IN
        else -> Mode.SIGNED_OUT
    }
    val appearance = Appearance(
        theme = ThemeId.fromWire(raw[MetaKey.THEME.wire]),
        accent = AccentId.fromWire(raw[MetaKey.HP_ACCENT.wire]),
        celebrations = raw[MetaKey.CELEBRATIONS.wire] != META_OFF,
        reduceMotion = raw[MetaKey.REDUCE_MOTION.wire] == META_ON,
        haptics = raw[MetaKey.HAPTICS.wire] != META_OFF,
    )
    return StoreMeta(
        mode = mode,
        appearance = appearance,
        welcomeSeen = raw[MetaKey.WELCOME_SEEN.wire] == META_TRUE_ONE,
        appLockEnabled = raw[MetaKey.APP_LOCK.wire] == META_ON,
        todayCompletedFolded = raw[MetaKey.TODAY_COMPLETED_FOLDED.wire] == META_ON,
        todayFoldedGroups = decodeFoldedGroupIds(raw[MetaKey.TODAY_FOLDED_GROUPS.wire]),
        tilesFoldedGroups = decodeFoldedGroupIds(raw[MetaKey.TILES_FOLDED_GROUPS.wire]),
        lastJournalId = raw[MetaKey.LAST_JOURNAL_ID.wire]?.takeIf { it.isNotEmpty() }?.let(::JournalId),
        scrollLimit = raw[MetaKey.SCROLL_LIMIT.wire],
        userId = raw[MetaKey.USER_ID.wire]?.takeIf { it.isNotEmpty() },
        userEmail = raw[MetaKey.USER_EMAIL.wire]?.takeIf { it.isNotEmpty() },
        userName = raw[MetaKey.USER_NAME.wire]?.takeIf { it.isNotEmpty() },
        server = raw[MetaKey.SERVER_URL.wire]?.takeIf { it.isNotEmpty() },
        signInEmails = when (raw[MetaKey.SIGN_IN_EMAILS.wire]) {
            META_ON -> true
            META_OFF -> false
            else -> null
        },
        guestPendingEmail = raw[MetaKey.GUEST_PENDING_EMAIL.wire]?.takeIf { it.isNotEmpty() },
        sessionEnded = signIn.ended,
    )
}

private fun decodeFoldedGroupIds(raw: String?): Set<GroupId> {
    if (raw.isNullOrEmpty()) return emptySet()
    val parsed = try {
        Json.parseToJsonElement(raw) as? JsonArray
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } ?: return emptySet()
    val out = LinkedHashSet<GroupId>(parsed.size)
    for (element in parsed) {
        val primitive = element as? JsonPrimitive ?: continue
        if (primitive.isString && primitive.content.isNotEmpty()) {
            out.add(GroupId(primitive.content))
        }
    }
    return out.toSet()
}
