package com.habitspen.feature.settings.account

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.Answer
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.SignOutResult
import com.habitspen.core.data.StoreMeta
import com.habitspen.core.data.StoreState
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val STOP_AFTER_MS = 5_000L

/** The card **Sign out of this phone?** as it stands. */
@Immutable
internal data class SignOutQuestion(
    /** How many changes haven't reached the server. */
    val waiting: Int,
    val isSigningOut: Boolean = false,
    /** The account a guest's data is still on its way into; signing out then needs a second yes. */
    val unfinishedFor: String? = null,
)

@Immutable
internal data class AccountUiState(
    /** The name as the account has it. */
    val name: String = "",
    val email: String = "",
    /** What is typed into **Name**; null while nothing was. */
    val typed: String? = null,
    val isSaving: Boolean = false,
    /** Why the name wasn't saved. */
    val problem: String? = null,
    val signOut: SignOutQuestion? = null,
    /** The name was saved; said once. */
    val isNameSaved: Boolean = false,
) {
    val canSave: Boolean
        get() = !isSaving && typed != null && typed.trimWhiteSpace() != name.trimWhiteSpace()
}

internal sealed interface AccountEvent {
    data class NameTyped(val name: String) : AccountEvent

    data object SaveName : AccountEvent

    data object AskSignOut : AccountEvent

    data object SignOut : AccountEvent

    data object StaySignedIn : AccountEvent

    data object NoticeShown : AccountEvent
}

/** The account's name and the way out of it (ST-02). */
internal class AccountViewModel(private val store: HabitStore) : ViewModel() {

    private val mutable = MutableStateFlow(AccountUiState())

    val state: StateFlow<AccountUiState> = combine(
        flow = store.state.filterIsInstance<StoreState.Ready>().map { it.snapshot.meta },
        flow2 = mutable,
    ) { meta, local -> local.named(meta) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), stored())

    init {
        // The page shows what the phone has at once and asks the server meanwhile.
        viewModelScope.launch { store.account.refresh() }
    }

    fun onEvent(event: AccountEvent) {
        when (event) {
            is AccountEvent.NameTyped -> mutable.update { it.copy(typed = event.name, problem = null) }

            AccountEvent.SaveName -> saveName()

            AccountEvent.AskSignOut -> askSignOut()

            AccountEvent.SignOut -> signOut()

            AccountEvent.StaySignedIn -> mutable.update { current ->
                if (current.signOut?.isSigningOut == true) current else current.copy(signOut = null)
            }

            AccountEvent.NoticeShown -> mutable.update { it.copy(isNameSaved = false) }
        }
    }

    private fun AccountUiState.named(meta: StoreMeta): AccountUiState =
        copy(name = meta.userName.orEmpty(), email = meta.userEmail.orEmpty())

    private fun stored(): AccountUiState {
        val ready = store.state.value as? StoreState.Ready ?: return AccountUiState()
        return AccountUiState().named(ready.snapshot.meta)
    }

    private fun saveName() {
        // From what is typed now, not from what the page last drew.
        val current = stored().let { mutable.value.copy(name = it.name) }
        val typed = current.typed ?: return
        if (!current.canSave) return
        mutable.update { it.copy(isSaving = true, problem = null) }
        viewModelScope.launch {
            when (val answer = store.account.actions.rename(typed)) {
                is Answer.Ok -> mutable.update { it.copy(isSaving = false, typed = null, isNameSaved = true) }
                is Answer.No -> mutable.update { it.copy(isSaving = false, problem = answer.problem.message) }
            }
        }
    }

    private fun askSignOut() {
        viewModelScope.launch {
            val waiting = store.sync.pendingChanges.first()
            mutable.update { it.copy(signOut = SignOutQuestion(waiting)) }
        }
    }

    private fun signOut() {
        val question = mutable.value.signOut ?: return
        if (question.isSigningOut) return
        mutable.update { it.copy(signOut = question.copy(isSigningOut = true)) }
        // Signing out removes the data from the phone, so it runs to its end also when the page is gone.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                val result = store.account.signOut(evenIfMoveUnfinished = question.unfinishedFor != null)
                if (result is SignOutResult.MoveUnfinished) {
                    mutable.update {
                        it.copy(signOut = question.copy(isSigningOut = false, unfinishedFor = result.email))
                    }
                }
            }
        }
    }
}
