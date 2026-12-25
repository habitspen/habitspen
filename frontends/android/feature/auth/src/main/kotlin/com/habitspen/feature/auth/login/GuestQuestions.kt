package com.habitspen.feature.auth.login

import com.habitspen.core.data.GuestChoice
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.LogInResult
import com.habitspen.core.data.WipeReason
import com.habitspen.core.data.WriteResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate

/** What the questions need from the page: what to do once logged in, or to try the log-in again. */
internal class LogInPath(val onLoggedIn: (moving: Boolean) -> Unit, val logInAgain: () -> Unit)

/**
 * The two questions a log-in may stop at: what becomes of a guest's data (GU-05), and of a move
 * that was never finished (C14). Nothing changes on the phone until one of them is answered.
 */
internal class GuestQuestions(
    private val store: HabitStore,
    private val clock: Clock,
    private val state: MutableStateFlow<LogInUiState>,
    private val scope: CoroutineScope,
    private val path: LogInPath,
) {
    private var choice: GuestChoice? = null
    private var backups = 0
    private var unfinishedStartsGuest = false

    fun ask(asked: GuestChoice) {
        // Nobody is left to answer: the sign-in just made is given back.
        if (!scope.isActive) {
            store.account.cancelGuestLogIn(asked)
            return
        }
        choice = asked
        val bring = Question.Bring(
            summary = asked.summary,
            email = asked.email,
            fileName = "habits-pen-backup-${LocalDate.now(clock)}.json",
        )
        state.update { it.copy(question = bring) }
    }

    /** A move to [email] was never finished; [startsGuest] says what was about to happen. */
    fun askAboutUnfinished(email: String, startsGuest: Boolean) {
        unfinishedStartsGuest = startsGuest
        state.update { it.copy(question = Question.Unfinished(email)) }
    }

    fun answer(addPhoneData: Boolean) {
        val asked = choice ?: return
        val question = bring() ?: return
        if (question.isBusy) return
        show(question.copy(isBusy = true, problem = null))
        scope.launch {
            // Finished also when the page goes meanwhile: the app hears how it ended.
            withContext(NonCancellable) { finished(store.account.finishGuestLogIn(asked, addPhoneData)) }
        }
    }

    private fun finished(result: LogInResult) {
        when (result) {
            LogInResult.LoggedIn -> done(moving = false)

            LogInResult.Moving -> done(moving = true)

            is LogInResult.UnfinishedMove -> {
                // The sign-in just made is given back; the card changes to the other question.
                drop()
                askAboutUnfinished(result.email, startsGuest = false)
            }

            is LogInResult.DoesNotFit -> bring()?.let { show(it.copy(isBusy = false, problem = result.message)) }

            is LogInResult.Failed -> bring()?.let {
                show(it.copy(isBusy = false, problem = result.problem.message))
            }

            is LogInResult.Choose -> ask(result.choice)
        }
    }

    private fun done(moving: Boolean) {
        choice = null
        state.update { it.copy(question = null, isDone = true) }
        path.onLoggedIn(moving)
    }

    fun setRemoving(removing: Boolean) {
        val question = bring() ?: return
        if (!question.isBusy) show(question.copy(isRemoving = removing, problem = null))
    }

    /** Closes the question; the phone is as before. */
    fun cancel() {
        val question = state.value.question ?: return
        if (question.isBusy) return
        drop()
        state.update { it.copy(question = null) }
    }

    /** Gives back a sign-in nobody will use. */
    fun drop() {
        choice?.let(store.account::cancelGuestLogIn)
        choice = null
    }

    fun saveBackup(target: BackupTarget, io: CoroutineDispatcher) {
        scope.launch {
            val saved = saveBackup(store, target, io)
            state.update { it.copy(backup = BackupNews(number = ++backups, isSaved = saved)) }
        }
    }

    fun logInToFinish() {
        val question = state.value.question as? Question.Unfinished ?: return
        state.update {
            it.copy(question = null, signUp = false, email = question.email, password = "", mistake = null)
        }
    }

    fun deleteUnfinished() {
        val question = state.value.question as? Question.Unfinished ?: return
        if (question.isBusy) return
        state.update { it.copy(question = question.copy(isBusy = true)) }
        scope.launch {
            val result = if (unfinishedStartsGuest) {
                store.startGuest(evenIfMoveUnfinished = true)
            } else {
                // A signed-out phone stays signed out; the log-in that was waiting goes on.
                store.wipe(WipeReason.START_WITHOUT_ACCOUNT)
            }
            state.update { it.copy(question = null) }
            if (!unfinishedStartsGuest && result is WriteResult.Saved) path.logInAgain()
        }
    }

    private fun bring(): Question.Bring? = state.value.question as? Question.Bring

    private fun show(question: Question.Bring) {
        state.update { it.copy(question = question) }
    }
}
