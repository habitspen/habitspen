package com.habitspen.feature.auth.reset

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.Answer
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.ResetTicket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val LINK_GONE = "link_gone"

/** Choosing the new password after the right code (AC-04). */
internal class NewPasswordViewModel(
    private val store: HabitStore,
    private val server: String,
    private val ticket: ResetTicket,
) : ViewModel() {

    private val mutableState = MutableStateFlow(NewPasswordUiState())
    val state: StateFlow<NewPasswordUiState> = mutableState.asStateFlow()

    fun onEvent(event: NewPasswordEvent) {
        when (event) {
            is NewPasswordEvent.Typed -> if (event.password != mutableState.value.password) {
                mutableState.update { it.copy(password = event.password, mistake = null) }
            }

            is NewPasswordEvent.TypedRepeat -> if (event.password != mutableState.value.repeat) {
                mutableState.update { it.copy(repeat = event.password, mistake = null) }
            }

            NewPasswordEvent.Submit -> submit()
        }
    }

    private fun submit() {
        val now = mutableState.value
        if (now.isBusy) return
        val mistake = when {
            now.password.isEmpty() -> ResetMistake.NoPassword
            now.password != now.repeat -> ResetMistake.Mismatch
            else -> null
        }
        if (mistake != null) {
            mutableState.update { it.copy(mistake = mistake) }
            return
        }
        mutableState.update { it.copy(isBusy = true, mistake = null) }
        viewModelScope.launch {
            when (val answer = store.account.resetPassword(server, ticket, now.password)) {
                is Answer.Ok -> mutableState.update { NewPasswordUiState(step = NewPasswordStep.DONE) }

                is Answer.No -> mutableState.update {
                    if (answer.problem.code == LINK_GONE) {
                        NewPasswordUiState(step = NewPasswordStep.EXPIRED)
                    } else {
                        it.copy(isBusy = false, mistake = ResetMistake.Said(answer.problem.message))
                    }
                }
            }
        }
    }
}
