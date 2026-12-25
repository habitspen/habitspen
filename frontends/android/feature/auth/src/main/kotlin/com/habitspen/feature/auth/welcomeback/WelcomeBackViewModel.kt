package com.habitspen.feature.auth.welcomeback

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.SyncStatus
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

private const val LONGEST_NAME = 18
private val SPACES = Regex("\\s+")

/** Whom the greeting is for, and how the first download is going. */
@Immutable
internal data class WelcomeBackUiState(
    /** The first word of the person's name; null with no name, or one too long for the line. */
    val firstName: String? = null,
    /** Nothing has arrived on this phone yet, so it isn't *back*. */
    val hasNoHabits: Boolean = true,
    val isSyncing: Boolean = false,
    val downloadedRows: Int = 0,
)

/** Follows the account as it arrives, for the greeting after a log-in. */
internal class WelcomeBackViewModel(store: HabitStore) : ViewModel() {

    val state: StateFlow<WelcomeBackUiState> = combine(store.state, store.sync.status, ::stateOf)
        .stateIn(viewModelScope, SharingStarted.Eagerly, stateOf(store.state.value, store.sync.status.value))

    private fun stateOf(stored: StoreState, sync: SyncStatus): WelcomeBackUiState {
        val snapshot = (stored as? StoreState.Ready)?.snapshot
        val first = snapshot?.meta?.userName?.trimWhiteSpace()?.split(SPACES)?.firstOrNull()
        return WelcomeBackUiState(
            firstName = first?.takeIf { it.isNotEmpty() && it.length <= LONGEST_NAME },
            hasNoHabits = snapshot?.habits.isNullOrEmpty(),
            isSyncing = sync.running,
            downloadedRows = sync.downloadedRows,
        )
    }
}
