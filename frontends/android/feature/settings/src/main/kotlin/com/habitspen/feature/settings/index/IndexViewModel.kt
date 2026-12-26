package com.habitspen.feature.settings.index

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Mode
import com.habitspen.core.data.StoreMeta
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.SyncStatus
import com.habitspen.core.model.DEFAULT_SERVER
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

private const val STOP_AFTER_MS = 5_000L

/** Whose account this phone holds. */
@Immutable
internal data class IndexAccount(val name: String, val email: String)

/** What stands beside **Data & sync** for an account, in the order the first that fits wins. */
@Immutable
internal sealed interface SyncValue {
    /** The value is drawn as a warning. */
    val isWarning: Boolean get() = false

    data object UpdateRequired : SyncValue {
        override val isWarning: Boolean get() = true
    }

    data object Downloading : SyncValue

    data object Syncing : SyncValue

    data object Offline : SyncValue {
        override val isWarning: Boolean get() = true
    }

    data class Waiting(val changes: Int) : SyncValue

    data object UpToDate : SyncValue
}

internal fun syncValue(status: SyncStatus, waiting: Int): SyncValue = when {
    status.updateRequired -> SyncValue.UpdateRequired
    status.running && status.firstDownload -> SyncValue.Downloading
    status.running -> SyncValue.Syncing
    status.offline -> SyncValue.Offline
    waiting > 0 -> SyncValue.Waiting(waiting)
    else -> SyncValue.UpToDate
}

@Immutable
internal data class IndexUiState(
    /** Null while the phone is a guest's. */
    val account: IndexAccount? = null,
    val sync: SyncValue = SyncValue.UpToDate,
    /** The server's address when it isn't the usual one. */
    val server: String? = null,
    val pendingEmail: String? = null,
)

/** What the Settings tab and its pages say about who uses the phone (ST-01, ST-02). */
internal class IndexViewModel(private val store: HabitStore) : ViewModel() {

    val state: StateFlow<IndexUiState> = combine(
        flow = store.state.filterIsInstance<StoreState.Ready>().map { it.snapshot.meta },
        flow2 = store.sync.status,
        flow3 = store.sync.pendingChanges.onStart { emit(0) },
    ) { meta, status, waiting -> meta.shown(status, waiting) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), stored())

    private fun stored(): IndexUiState {
        val ready = store.state.value as? StoreState.Ready ?: return IndexUiState()
        return ready.snapshot.meta.shown(store.sync.status.value, waiting = 0)
    }

    private fun StoreMeta.shown(status: SyncStatus, waiting: Int): IndexUiState {
        if (mode == Mode.GUEST) return IndexUiState(pendingEmail = guestPendingEmail)
        if (mode != Mode.SIGNED_IN) return IndexUiState()
        return IndexUiState(
            account = IndexAccount(name = userName.orEmpty(), email = userEmail.orEmpty()),
            sync = syncValue(status, waiting),
            server = server?.takeIf { it != DEFAULT_SERVER },
        )
    }
}
