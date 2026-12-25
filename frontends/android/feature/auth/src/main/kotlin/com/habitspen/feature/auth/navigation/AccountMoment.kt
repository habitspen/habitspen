package com.habitspen.feature.auth.navigation

import androidx.compose.runtime.Immutable

/** What the account screens tell the app about, which outlives them. */
@Immutable
public sealed interface AccountMoment {
    /** Somebody is typing their password in: what follows is theirs, so App Lock doesn't ask again. */
    public data object LoggingIn : AccountMoment

    /** The phone holds the account now; with [moving], a guest's data is on its way into it. */
    public data class LoggedIn(val moving: Boolean) : AccountMoment
}
