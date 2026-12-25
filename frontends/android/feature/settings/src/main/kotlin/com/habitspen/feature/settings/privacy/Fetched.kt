package com.habitspen.feature.settings.privacy

import androidx.compose.runtime.Immutable
import com.habitspen.core.data.Answer

/** A part of a page that is asked of the server each time the page is opened. */
@Immutable
internal sealed interface Fetched<out T> {
    data object Loading : Fetched<Nothing>

    /** [message] is the server's or the store's reason; [isOffline] says the phone couldn't ask. */
    data class Failed(val message: String, val isOffline: Boolean) : Fetched<Nothing>

    data class Have<T>(val value: T) : Fetched<T>
}

internal fun <T, R> Answer<T>.fetched(value: (T) -> R): Fetched<R> = when (this) {
    is Answer.Ok -> Fetched.Have(value(this.value))
    is Answer.No -> Fetched.Failed(message = problem.message, isOffline = problem.offline)
}
