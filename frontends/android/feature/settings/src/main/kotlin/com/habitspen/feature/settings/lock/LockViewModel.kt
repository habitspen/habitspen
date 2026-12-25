package com.habitspen.feature.settings.lock

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.StoreState
import com.habitspen.core.security.AppLock
import com.habitspen.core.security.LockProblem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val STOP_AFTER_MS = 5_000L

/** [problem] is why the last try didn't work, until the toast about it was shown. */
@Immutable
internal data class LockUiState(
    val isOn: Boolean = false,
    val isAsking: Boolean = false,
    val problem: LockProblem? = null,
)

internal sealed interface LockEvent {
    /** The switch was tapped: ask the owner, then write. */
    data class Turn(val on: Boolean) : LockEvent

    /** The toast about the problem was shown. */
    data object ProblemShown : LockEvent
}

/** The switch for App Lock on **Privacy & security**, and the word beside that row (ST-05). */
internal class LockViewModel(private val store: HabitStore, private val lock: AppLock) : ViewModel() {

    private val problem = MutableStateFlow<LockProblem?>(null)

    val state: StateFlow<LockUiState> = combine(
        flow = store.state.filterIsInstance<StoreState.Ready>().map { it.snapshot.meta.appLockEnabled },
        flow2 = lock.state.map { it.isAsking },
        flow3 = problem,
    ) { isOn, isAsking, failed -> LockUiState(isOn = isOn, isAsking = isAsking, problem = failed) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), stored())

    fun onEvent(event: LockEvent) {
        when (event) {
            // The switch moves only when the store does, after the owner said yes.
            is LockEvent.Turn -> viewModelScope.launch { problem.value = lock.setEnabled(event.on) }

            LockEvent.ProblemShown -> problem.value = null
        }
    }

    private fun stored(): LockUiState {
        val ready = store.state.value as? StoreState.Ready ?: return LockUiState()
        return LockUiState(isOn = ready.snapshot.meta.appLockEnabled)
    }
}
