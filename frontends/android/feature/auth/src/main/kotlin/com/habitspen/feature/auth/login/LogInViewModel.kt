package com.habitspen.feature.auth.login

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.Answer
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.LogInResult
import com.habitspen.core.data.Mode
import com.habitspen.core.data.Problem
import com.habitspen.core.data.StoreMeta
import com.habitspen.core.data.StoreState
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.feature.auth.navigation.AccountMoment
import com.habitspen.feature.auth.parts.Cooldown
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock

private const val LEAST_PASSWORD = 8
private const val RESEND_SECONDS = 60
private const val UNVERIFIED = "email_unverified"
private const val EMAIL_TAKEN = "email_taken"
private const val WEAK_PASSWORD = "weak_password"
private const val KEY_SIGN_UP = "signUp"
private const val KEY_NAME = "name"
private const val KEY_EMAIL = "email"
private const val KEY_SERVER = "server"
private const val KEY_SHOWS_SERVER = "showsServer"
private const val KEY_SENT_TO = "sentTo"

/**
 * Logging in and signing up (AC-02, AC-03, GU-03). What was typed outlives the app being closed by
 * Android; a password never does (C43). [moment] tells the app, which outlives this page.
 */
internal class LogInViewModel(
    private val store: HabitStore,
    clock: Clock,
    private val saved: SavedStateHandle,
    private val moment: (AccountMoment) -> Unit,
    startsAtSignUp: Boolean,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val mutableState = MutableStateFlow(firstState(startsAtSignUp))
    val state: StateFlow<LogInUiState> = mutableState.asStateFlow()

    private val questions = GuestQuestions(
        store = store,
        clock = clock,
        state = mutableState,
        scope = viewModelScope,
        path = LogInPath(onLoggedIn = { moment(AccountMoment.LoggedIn(it)) }, logInAgain = ::submit),
    )

    // The server's own words for a wait, kept so that the time in them can run.
    private var isWaitRunning = false
    private val submitWait = Cooldown(clock, viewModelScope, ::onSubmitWait)
    private val resendWait = Cooldown(
        clock,
        viewModelScope,
    ) { left -> mutableState.update { it.copy(resendWait = left) } }

    // The address the server was last asked about, and whether it answered.
    private var asking: Job? = null
    private var isAnswered = false

    init {
        askServer()
        viewModelScope.launch { store.state.collect(::onStore) }
    }

    fun onEvent(event: LogInEvent) {
        when (event) {
            is LogInEvent.Typed -> typed(event.field, event.text)
            is LogInEvent.SwitchMode -> switchMode(event.signUp)
            LogInEvent.Submit -> submit()
            LogInEvent.SendNewLink -> resend(mutableState.value.email.trimWhiteSpace())
            LogInEvent.SendAgain -> mutableState.value.sentTo?.let(::resend)
            LogInEvent.BackToLogIn -> backToLogIn()
            LogInEvent.ToggleServer -> change { it.copy(showsServer = !it.showsServer) }
            LogInEvent.ServerTyped -> askServer()
            LogInEvent.Resumed -> resumed()
            LogInEvent.StartWithoutAccount -> startWithoutAccount()
            is LogInEvent.Answering -> onQuestion(event)
        }
    }

    private fun resumed() {
        if (!isAnswered) askServer()
        submitWait.sync()
        resendWait.sync()
    }

    private fun onQuestion(event: LogInEvent.Answering) {
        when (event) {
            LogInEvent.AddPhoneData -> questions.answer(addPhoneData = true)
            LogInEvent.AskToRemove -> questions.setRemoving(true)
            LogInEvent.BackInQuestion -> questions.setRemoving(false)
            LogInEvent.RemoveAndLogIn -> questions.answer(addPhoneData = false)
            LogInEvent.CancelQuestion -> questions.cancel()
            is LogInEvent.SaveBackup -> questions.saveBackup(event.target, io)
            LogInEvent.LogInToFinish -> questions.logInToFinish()
            LogInEvent.DeleteUnfinished -> questions.deleteUnfinished()
        }
    }

    override fun onCleared() {
        questions.drop()
    }

    private fun firstState(startsAtSignUp: Boolean): LogInUiState {
        val meta = meta() ?: StoreMeta()
        val isGuest = meta.mode == Mode.GUEST
        val waiting = meta.guestPendingEmail.takeIf { isGuest }
        return LogInUiState(
            // Signed up already: what is left is logging in once the address is confirmed.
            signUp = saved.get<Boolean>(KEY_SIGN_UP) ?: (startsAtSignUp && waiting == null),
            isGuest = isGuest,
            waitingEmail = waiting,
            name = saved[KEY_NAME] ?: "",
            email = saved[KEY_EMAIL] ?: waiting ?: meta.userEmail.orEmpty(),
            server = saved[KEY_SERVER] ?: meta.server ?: DEFAULT_SERVER,
            showsServer = saved[KEY_SHOWS_SERVER] ?: false,
            hasNoData = !isGuest && meta.userEmail == null,
            ended = meta.sessionEnded,
            sentTo = saved[KEY_SENT_TO],
        )
    }

    private fun meta(): StoreMeta? = (store.state.value as? StoreState.Ready)?.snapshot?.meta

    private fun onStore(stored: StoreState) {
        val meta = (stored as? StoreState.Ready)?.snapshot?.meta ?: return
        mutableState.update {
            val isGuest = meta.mode == Mode.GUEST
            it.copy(
                isGuest = isGuest,
                waitingEmail = meta.guestPendingEmail.takeIf { isGuest },
                hasNoData = !isGuest && meta.userEmail == null,
                ended = meta.sessionEnded,
            )
        }
    }

    /** Changes the page and keeps what may be kept, should Android close the app. */
    private fun change(to: (LogInUiState) -> LogInUiState) {
        mutableState.update(to)
        val now = mutableState.value
        saved[KEY_SIGN_UP] = now.signUp
        saved[KEY_NAME] = now.name
        saved[KEY_EMAIL] = now.email
        saved[KEY_SERVER] = now.server
        saved[KEY_SHOWS_SERVER] = now.showsServer
        saved[KEY_SENT_TO] = now.sentTo
    }

    private fun typed(field: LogInField, text: String) {
        change {
            val cleared = it.copy(
                mistake = it.mistake?.takeIf { _ -> isWaitRunning }?.copy(blame = Blame.BOTH),
                note = null,
            )
            when (field) {
                LogInField.NAME -> cleared.copy(name = text)
                LogInField.EMAIL -> cleared.copy(email = text)
                LogInField.PASSWORD -> cleared.copy(password = text)
                LogInField.SERVER -> cleared.copy(server = text)
            }
        }
    }

    private fun switchMode(signUp: Boolean) {
        val now = mutableState.value
        if (now.signUp == signUp || now.isBusy) return
        change { it.copy(signUp = signUp, mistake = null, note = null) }
    }

    private fun askServer() {
        val server = mutableState.value.server
        asking?.cancel()
        asking = viewModelScope.launch {
            val answer = store.account.features(server)
            val offered = (answer as? Answer.Ok)?.value
            isAnswered = offered != null
            change {
                val canSignUp = offered?.signUp ?: true
                it.copy(canSignUp = canSignUp, canReset = offered?.email ?: true, signUp = it.signUp && canSignUp)
            }
        }
    }

    private fun submit() {
        val now = mutableState.value
        if (now.isBusy || now.isDone || now.submitWait > 0) return
        val email = now.email.trimWhiteSpace()
        val wrong = firstMistake(now, email)
        if (wrong != null) {
            change { it.copy(mistake = wrong, note = null) }
            return
        }
        if (!isAnswered && asking?.isActive != true) askServer()
        change { it.copy(isBusy = true, mistake = null, note = null) }
        viewModelScope.launch { if (now.signUp) signUp(now, email) else logIn(now, email) }
    }

    private fun firstMistake(now: LogInUiState, email: String): Mistake? = when {
        email.isEmpty() || now.password.isEmpty() ->
            Mistake(Words.Empty, if (email.isNotEmpty()) Blame.PASSWORD else Blame.BOTH)

        now.signUp && now.password.length < LEAST_PASSWORD -> Mistake(Words.ShortPassword, Blame.PASSWORD)

        else -> null
    }

    private suspend fun signUp(now: LogInUiState, email: String) {
        val answer = store.account.signUp(server = now.server, email = email, password = now.password, name = now.name)
        change { it.copy(isBusy = false) }
        when (answer) {
            is Answer.Ok -> {
                resendWait.start(RESEND_SECONDS)
                change { it.copy(sentTo = email, password = "") }
            }

            is Answer.No -> {
                val isMine = now.waitingEmail.equals(email, ignoreCase = true)
                if (answer.problem.code == EMAIL_TAKEN && isMine) {
                    // The account this guest signed up for is confirmed now.
                    change { it.copy(signUp = false, note = Note.Confirmed) }
                } else {
                    refused(answer.problem, blameOf(answer.problem.code))
                }
            }
        }
    }

    // Once sent, the log-in is followed to its end, also if the page is left meanwhile.
    private suspend fun logIn(now: LogInUiState, email: String): Unit = withContext(NonCancellable) {
        moment(AccountMoment.LoggingIn)
        val result = store.account.logIn(now.server, email, now.password)
        change { it.copy(isBusy = false) }
        when (result) {
            LogInResult.LoggedIn -> loggedIn(moving = false)
            LogInResult.Moving -> loggedIn(moving = true)
            is LogInResult.Choose -> questions.ask(result.choice)
            is LogInResult.UnfinishedMove -> questions.askAboutUnfinished(result.email, startsGuest = false)
            is LogInResult.DoesNotFit -> change { it.copy(mistake = Mistake(Words.Said(result.message))) }
            is LogInResult.Failed -> refused(result.problem, blameOf(result.problem.code))
        }
    }

    private fun loggedIn(moving: Boolean) {
        change { it.copy(isDone = true) }
        moment(AccountMoment.LoggedIn(moving))
    }

    private fun blameOf(code: String?): Blame = when (code) {
        UNVERIFIED -> Blame.NEITHER
        EMAIL_TAKEN -> Blame.EMAIL
        WEAK_PASSWORD -> Blame.PASSWORD
        else -> Blame.BOTH
    }

    private fun refused(problem: Problem, blame: Blame) {
        change { it.copy(mistake = Mistake(Words.Said(problem.message), blame)) }
        val wait = problem.retryAfter?.inWholeSeconds?.toInt() ?: return
        if (wait > 0) {
            isWaitRunning = true
            submitWait.start(wait)
        }
    }

    private fun onSubmitWait(left: Int) {
        mutableState.update { it.copy(submitWait = left) }
        if (left > 0 || !isWaitRunning) return
        isWaitRunning = false
        change { it.copy(mistake = null, note = Note.TryAgainNow) }
    }

    private fun resend(email: String) {
        val now = mutableState.value
        if (now.isBusy || now.resendWait > 0) return
        change { it.copy(isBusy = true, mistake = null, note = null) }
        viewModelScope.launch {
            val answer = store.account.resendConfirmation(now.server, email)
            change { it.copy(isBusy = false) }
            when (answer) {
                is Answer.Ok -> {
                    change { it.copy(note = Note.Said(answer.value)) }
                    resendWait.start(RESEND_SECONDS)
                }

                is Answer.No -> {
                    change { it.copy(mistake = Mistake(Words.Said(answer.problem.message))) }
                    val wait = answer.problem.retryAfter?.inWholeSeconds?.toInt() ?: 0
                    if (wait > resendWait.secondsLeft) resendWait.start(wait)
                }
            }
        }
    }

    private fun backToLogIn() {
        resendWait.stop()
        change {
            it.copy(
                email = it.sentTo ?: it.email,
                sentTo = null,
                signUp = false,
                resendWait = 0,
                mistake = null,
                note = null,
            )
        }
    }

    private fun startWithoutAccount() {
        if (mutableState.value.isBusy) return
        viewModelScope.launch {
            val unfinished = store.account.unfinishedMove()
            if (unfinished != null) {
                questions.askAboutUnfinished(unfinished, startsGuest = true)
            } else {
                // Home takes the page's place once it is saved.
                store.startGuest()
            }
        }
    }
}
