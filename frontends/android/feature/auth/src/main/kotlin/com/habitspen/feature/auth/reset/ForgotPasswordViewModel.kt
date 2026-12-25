package com.habitspen.feature.auth.reset

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.Answer
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Problem
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.feature.auth.parts.Cooldown
import com.habitspen.feature.auth.parts.formatRateLimitMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock

private const val KEY_EMAIL = "email"

/** Asking for a code to choose a new password with (AC-04). */
internal class ForgotPasswordViewModel(
    private val store: HabitStore,
    clock: Clock,
    private val server: String,
    email: String,
    private val saved: SavedStateHandle,
) : ViewModel() {

    private val mutableState = MutableStateFlow(ForgotUiState(email = saved[KEY_EMAIL] ?: email))
    val state: StateFlow<ForgotUiState> = mutableState.asStateFlow()

    // The server's words for a wait, kept so that the time in them can run.
    private var limit: String? = null
    private val wait = Cooldown(clock, viewModelScope, ::onWait)

    fun onEvent(event: ForgotEvent) {
        when (event) {
            is ForgotEvent.Typed -> typed(event.email)
            ForgotEvent.Send -> send()
            ForgotEvent.Opened -> mutableState.update { it.copy(codeSentTo = null) }
            ForgotEvent.Resumed -> wait.sync()
        }
    }

    private fun typed(email: String) {
        if (email == mutableState.value.email) return
        saved[KEY_EMAIL] = email
        mutableState.update { it.copy(email = email, mistake = it.mistake.takeIf { _ -> limit != null }) }
    }

    private fun send() {
        val now = mutableState.value
        if (now.isBusy || now.wait > 0) return
        val email = now.email.trimWhiteSpace()
        if (email.isEmpty()) {
            mutableState.update { it.copy(mistake = ResetMistake.NoEmail) }
            return
        }
        mutableState.update { it.copy(isBusy = true, mistake = null) }
        viewModelScope.launch {
            when (val answer = store.account.sendResetCode(server, email)) {
                is Answer.Ok -> mutableState.update { it.copy(isBusy = false, codeSentTo = email) }
                is Answer.No -> refused(answer.problem)
            }
        }
    }

    private fun refused(problem: Problem) {
        mutableState.update { it.copy(isBusy = false, mistake = ResetMistake.Said(problem.message)) }
        val seconds = problem.retryAfter?.inWholeSeconds?.toInt() ?: return
        if (seconds <= 0) return
        limit = problem.message
        wait.start(seconds)
    }

    private fun onWait(left: Int) {
        val said = limit
        if (left == 0) limit = null
        mutableState.update {
            val mistake = when {
                said == null -> it.mistake
                left > 0 -> ResetMistake.Said(formatRateLimitMessage(said, left))
                else -> null
            }
            it.copy(wait = left, mistake = mistake)
        }
    }
}
