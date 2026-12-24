package com.habitspen.feature.settings.appearance

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.Appearance
import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val STOP_AFTER_MS = 5_000L

/** [failure] is set when a choice couldn't be written: true when the phone is full. */
@Immutable
internal data class AppearanceUiState(val appearance: Appearance = Appearance(), val failure: Boolean? = null)

internal sealed interface AppearanceEvent {
    /** Something was chosen or switched. */
    data class Choose(val setting: DeviceSetting) : AppearanceEvent

    /** The toast about a failed write was shown. */
    data object FailureShown : AppearanceEvent
}

/** The choices of the Appearance page, each written as soon as it is made (ST-03). */
internal class AppearanceViewModel(private val store: HabitStore) : ViewModel() {

    private val failure = MutableStateFlow<Boolean?>(null)

    val state: StateFlow<AppearanceUiState> = combine(
        store.state.filterIsInstance<StoreState.Ready>().map { it.snapshot.meta.appearance },
        failure,
    ) { appearance, failed -> AppearanceUiState(appearance = appearance, failure = failed) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), stored())

    fun onEvent(event: AppearanceEvent) {
        when (event) {
            is AppearanceEvent.Choose -> viewModelScope.launch {
                val result = store.settings.set(event.setting)
                if (result is WriteResult.Failed) failure.value = result.storageFull
            }

            AppearanceEvent.FailureShown -> failure.value = null
        }
    }

    private fun stored(): AppearanceUiState {
        val ready = store.state.value as? StoreState.Ready ?: return AppearanceUiState()
        return AppearanceUiState(appearance = ready.snapshot.meta.appearance)
    }
}
