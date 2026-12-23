package com.habitspen.feature.auth.welcome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

/** Prepares Welcome. Its preview never reads or writes the database; only starting does. */
internal class WelcomeViewModel(private val store: HabitStore, private val clock: Clock) : ViewModel() {

    private val mutableState = MutableStateFlow(WelcomeUiState(today = LocalDate.now(clock)))
    private var starting: Job? = null

    val state: StateFlow<WelcomeUiState> = mutableState.asStateFlow()

    fun onEvent(event: WelcomeEvent) {
        when (event) {
            WelcomeEvent.Shown -> beginAgain()

            WelcomeEvent.StartWithoutAccount -> start()

            is WelcomeEvent.TickDemo -> mutableState.update {
                it.ticked(
                    habit = event.habit,
                    on = LocalDate.now(clock),
                )
            }

            is WelcomeEvent.DemoPlayed -> mutableState.update { it.played(event.readDone, on = LocalDate.now(clock)) }
        }
    }

    /** Welcome comes back after everything was deleted, or after "can't open"; it begins again then. */
    private fun beginAgain() {
        if (mutableState.value.isStarting && starting?.isActive != true) {
            mutableState.value = WelcomeUiState(today = LocalDate.now(clock))
        }
    }

    private fun start() {
        if (mutableState.value.isStarting) return
        mutableState.update { it.copy(isStarting = true) }
        // Home takes Welcome's place once it is saved, and "can't open" if it can't be, so the button
        // stays as it is meanwhile.
        starting = viewModelScope.launch { store.startGuest() }
    }
}
