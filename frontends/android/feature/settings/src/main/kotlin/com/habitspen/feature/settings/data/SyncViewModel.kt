package com.habitspen.feature.settings.data

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.SyncStatus
import com.habitspen.core.model.timeAgo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant

private const val STOP_AFTER_MS = 5_000L

/** The card's first line, in the order the first that fits wins. */
@Immutable
internal sealed interface SyncHeadline {
    data object FirstDownload : SyncHeadline

    data object Syncing : SyncHeadline

    /** [message] says what to do; null when the server gave none. */
    data class UpdateRequired(val message: String?) : SyncHeadline

    data object Offline : SyncHeadline

    data class Problem(val message: String) : SyncHeadline

    /** [ago] is how long ago the last round ended well, such as `2 minutes ago`. */
    data class Synced(val ago: String) : SyncHeadline

    data object NeverSynced : SyncHeadline
}

/** The card's second line. */
@Immutable
internal sealed interface SyncDetail {
    /** [items] rows have come down; none yet says only that they are coming. */
    data class Downloading(val items: Int) : SyncDetail

    data object Uploading : SyncDetail

    /** [changes] wait to go up. */
    data class Waiting(val changes: Int) : SyncDetail
}

/** What **Sync now** came to; said once. */
@Immutable
internal sealed interface SyncNotice {
    data object Synced : SyncNotice

    /** [message] is why not; null when nothing said why. */
    data class Failed(val message: String?) : SyncNotice
}

@Immutable
internal data class SyncCardState(
    val headline: SyncHeadline = SyncHeadline.NeverSynced,
    val detail: SyncDetail = SyncDetail.Waiting(changes = 0),
    /** Changes the server refused, until dismissed. */
    val refused: String? = null,
    /** What the server has no room for, one line each (C17). */
    val onlyHere: List<String> = emptyList(),
    val isSyncing: Boolean = false,
    val notice: SyncNotice? = null,
)

internal sealed interface SyncEvent {
    data object SyncNow : SyncEvent

    data object Dismiss : SyncEvent

    data object NoticeShown : SyncEvent
}

private class SyncLocal(val notice: SyncNotice? = null, val dismissed: List<String> = emptyList())

/** How an account's sync is doing, and **Sync now** (ST-06, SY-03). */
internal class SyncViewModel(private val store: HabitStore, private val clock: Clock) : ViewModel() {

    private val local = MutableStateFlow(SyncLocal())

    val state: StateFlow<SyncCardState> = combine(
        flow = store.sync.status,
        flow2 = store.sync.pendingChanges.onStart { emit(0) },
        flow3 = local,
    ) { status, waiting, here -> card(status, waiting, here) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_AFTER_MS),
            card(store.sync.status.value, waiting = 0, here = SyncLocal()),
        )

    fun onEvent(event: SyncEvent) {
        when (event) {
            SyncEvent.SyncNow -> syncNow()

            SyncEvent.Dismiss -> {
                local.update { SyncLocal(it.notice, dismissed = store.sync.status.value.onlyOnThisPhone) }
                store.sync.dismissRefused()
            }

            SyncEvent.NoticeShown -> local.update { SyncLocal(dismissed = it.dismissed) }
        }
    }

    private fun syncNow() {
        if (store.sync.status.value.running) return
        viewModelScope.launch {
            val isDone = store.sync.syncNow()
            val notice = if (isDone) SyncNotice.Synced else SyncNotice.Failed(store.sync.status.value.problem)
            local.update { SyncLocal(notice, it.dismissed) }
        }
    }

    private fun card(status: SyncStatus, waiting: Int, here: SyncLocal): SyncCardState = SyncCardState(
        headline = headline(status),
        detail = detail(status, waiting),
        refused = status.refused,
        onlyHere = status.onlyOnThisPhone.takeIf { it != here.dismissed }.orEmpty(),
        isSyncing = status.running,
        notice = here.notice,
    )

    private fun headline(status: SyncStatus): SyncHeadline {
        val problem = status.problem
        val last = status.lastSyncedAt
        return when {
            status.running -> if (status.firstDownload) SyncHeadline.FirstDownload else SyncHeadline.Syncing
            status.updateRequired -> SyncHeadline.UpdateRequired(problem)
            status.offline -> SyncHeadline.Offline
            problem != null -> SyncHeadline.Problem(problem)
            last != null -> SyncHeadline.Synced(timeAgo(Instant.ofEpochMilli(last), clock))
            else -> SyncHeadline.NeverSynced
        }
    }

    private fun detail(status: SyncStatus, waiting: Int): SyncDetail = when {
        !status.running -> SyncDetail.Waiting(waiting)
        status.firstDownload || status.downloading -> SyncDetail.Downloading(status.downloadedRows)
        else -> SyncDetail.Uploading
    }
}
