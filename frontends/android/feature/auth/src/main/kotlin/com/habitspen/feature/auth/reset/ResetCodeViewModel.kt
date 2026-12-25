package com.habitspen.feature.auth.reset

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.Answer
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Problem
import com.habitspen.feature.auth.parts.Cooldown
import com.habitspen.feature.auth.parts.formatRateLimitMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock

/** As long as the server itself makes one wait between two codes. */
internal const val RESEND_WAIT_SECONDS: Int = 60

/** The sixth digit is seen before it is checked. */
private const val CHECK_AFTER_MS = 120L

/** ACCEPT is spelled out and read before the next page: five letters of 62 ms and 900 ms. */
private const val ACCEPTED_MS = 1_210L

/** The same for FAILED: five letters of 44 ms and 1,100 ms. */
private const val FAILED_MS = 1_320L

private const val WRONG_CODE = "code_wrong"

/** Checking the code from the email (AC-04). Neither the code nor what it earns is saved (C43). */
internal class ResetCodeViewModel(
    private val store: HabitStore,
    clock: Clock,
    private val server: String,
    private val email: String,
) : ViewModel() {

    private val mutableState = MutableStateFlow(CodeUiState())
    val state: StateFlow<CodeUiState> = mutableState.asStateFlow()

    // The server's words for a wait, kept so that the time in them can run.
    private var limit: String? = null
    private val wait = Cooldown(clock, viewModelScope, ::onWait)
    private var checking: Job? = null

    init {
        wait.start(RESEND_WAIT_SECONDS)
    }

    fun onEvent(event: CodeEvent) {
        when (event) {
            is CodeEvent.Typed -> typed(event.text)
            CodeEvent.Check -> check()
            CodeEvent.Resend -> resend()
            CodeEvent.Resumed -> wait.sync()
        }
    }

    private fun typed(text: String) {
        val now = mutableState.value
        val code = text.filter { it in '0'..'9' }.take(CODE_LENGTH)
        if (now.phase != CodePhase.IDLE || code == now.code) return
        checking?.cancel()
        mutableState.update { it.copy(code = code, note = null, mistake = it.mistake.takeIf { _ -> limit != null }) }
        if (code.length < CODE_LENGTH) return
        checking = viewModelScope.launch {
            delay(CHECK_AFTER_MS)
            verify()
        }
    }

    private fun check() {
        val now = mutableState.value
        if (now.phase != CodePhase.IDLE) return
        if (now.code.length < CODE_LENGTH) {
            mutableState.update { it.copy(mistake = ResetMistake.ShortCode, note = null) }
            return
        }
        checking?.cancel()
        checking = viewModelScope.launch { verify() }
    }

    private suspend fun verify() {
        val code = mutableState.value.code
        mutableState.update { it.copy(phase = CodePhase.VERIFYING, mistake = null, note = null) }
        when (val answer = store.account.checkResetCode(server, email, code)) {
            is Answer.Ok -> {
                mutableState.update { it.copy(phase = CodePhase.ACCEPTED) }
                delay(ACCEPTED_MS)
                mutableState.update { it.copy(ticket = answer.value) }
            }

            is Answer.No -> refused(answer.problem)
        }
    }

    private suspend fun refused(problem: Problem) {
        // Only a wrong code is spelled out; a lost connection or too many tries are just said.
        if (problem.code == WRONG_CODE) {
            mutableState.update { it.copy(phase = CodePhase.FAILED) }
            delay(FAILED_MS)
        }
        val said = ResetMistake.Said(problem.message)
        mutableState.update { it.copy(code = "", phase = CodePhase.IDLE, mistake = said) }
        holdBack(problem)
    }

    private fun resend() {
        val now = mutableState.value
        if (now.resendWait > 0 || now.isResending || now.phase != CodePhase.IDLE) return
        checking?.cancel()
        mutableState.update { it.copy(isResending = true, mistake = null, note = null) }
        viewModelScope.launch {
            when (val answer = store.account.sendResetCode(server, email)) {
                is Answer.Ok -> {
                    limit = null
                    mutableState.update { it.copy(isResending = false, code = "", note = CodeNote.SENT_AGAIN) }
                    wait.start(RESEND_WAIT_SECONDS)
                }

                is Answer.No -> {
                    val said = ResetMistake.Said(answer.problem.message)
                    mutableState.update { it.copy(isResending = false, mistake = said) }
                    holdBack(answer.problem)
                }
            }
        }
    }

    /** A server that asks for a longer wait than the one running gets it. */
    private fun holdBack(problem: Problem) {
        val seconds = problem.retryAfter?.inWholeSeconds?.toInt() ?: return
        if (seconds <= wait.secondsLeft) return
        limit = problem.message
        wait.start(seconds)
    }

    private fun onWait(left: Int) {
        val said = limit
        if (left == 0) limit = null
        mutableState.update {
            when {
                said == null -> it.copy(resendWait = left)
                left > 0 -> it.copy(resendWait = left, mistake = ResetMistake.Said(formatRateLimitMessage(said, left)))
                else -> it.copy(resendWait = left, mistake = null, note = CodeNote.TRY_NOW)
            }
        }
    }
}
