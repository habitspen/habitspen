package com.habitspen.core.data

import com.habitspen.core.network.ApiFailure

/** How the sync is doing. */
public data class SyncStatus(
    /** A round is under way. */
    val running: Boolean = false,
    /** It is the first one, which brings the account's data onto this phone. */
    val firstDownload: Boolean = false,
    /** It is fetching rather than sending. */
    val downloading: Boolean = false,
    /** Rows this round has brought so far. */
    val downloadedRows: Int = 0,
    /** When the last round finished well, in UTC milliseconds; null since the app started. */
    val lastSyncedAt: Long? = null,
    /** Why the last round failed, ready to show. */
    val problem: String? = null,
    /** It failed because the server wasn't reached. */
    val offline: Boolean = false,
    /** This version of the app is too old for the server. */
    val updateRequired: Boolean = false,
    /** Changes the server refused, ready to show, until dismissed. */
    val refused: String? = null,
    /** What the server has no room for or can't take, one line each, ready to show (C17). */
    val onlyOnThisPhone: List<String> = emptyList(),
)

/** How a round ended. */
internal sealed interface RoundEnd {
    /** It went through; [refused] changes were not saved. */
    data class Done(val refused: Refused) : RoundEnd

    /** The sign-in it ran for isn't in use any more. */
    data object Superseded : RoundEnd

    /** A request failed. */
    data class Failed(val failure: ApiFailure) : RoundEnd

    /** The server's answer or this phone's file made no sense. */
    data object Broken : RoundEnd
}

/** What a round tells while it runs. */
internal class RoundNews(val firstDownload: Boolean, val downloading: Boolean, val rows: Int)
