package com.habitspen.feature.settings.account

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.Answer
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.StoreState
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
internal data class AccountSheetState(
    /** The sheet that is open. */
    val form: AccountForm? = null,
    /** The password was changed; said once. */
    val isPasswordChanged: Boolean = false,
)

internal sealed interface AccountSheetEvent {
    data class Open(val sheet: AccountSheet) : AccountSheetEvent

    data object Close : AccountSheetEvent

    data class Typed(val field: AccountField, val text: String) : AccountSheetEvent

    /** The cursor left the field. */
    data class Left(val field: AccountField) : AccountSheetEvent

    data object Submit : AccountSheetEvent

    data object NoticeShown : AccountSheetEvent
}

/** **Change email**, **Change password** and **Delete your account?** (ST-02). */
internal class AccountSheetViewModel(private val store: HabitStore) : ViewModel() {

    private val mutable = MutableStateFlow(AccountSheetState())
    val state: StateFlow<AccountSheetState> = mutable.asStateFlow()

    fun onEvent(event: AccountSheetEvent) {
        when (event) {
            is AccountSheetEvent.Open -> open(event.sheet)

            AccountSheetEvent.Close -> mutable.update { current ->
                if (current.form?.isBusy == true) current else current.copy(form = null)
            }

            is AccountSheetEvent.Typed -> change<AccountForm> { typed(event.field, event.text) }

            is AccountSheetEvent.Left -> change<AccountForm> { left(event.field) }

            AccountSheetEvent.Submit -> submit()

            AccountSheetEvent.NoticeShown -> mutable.update { it.copy(isPasswordChanged = false) }
        }
    }

    private fun open(sheet: AccountSheet) {
        val ready = store.state.value as? StoreState.Ready ?: return
        val form = when (sheet) {
            AccountSheet.CHANGE_EMAIL -> AccountForm.Email(current = ready.snapshot.meta.userEmail.orEmpty())
            AccountSheet.CHANGE_PASSWORD -> AccountForm.Password()
            AccountSheet.DELETE_ACCOUNT -> AccountForm.Delete()
        }
        mutable.update { if (it.form == null) it.copy(form = form) else it }
    }

    /** Changes the form of kind [F] as it is now, so nothing typed meanwhile is lost. */
    private inline fun <reified F : AccountForm> change(crossinline edit: F.() -> AccountForm) {
        mutable.update { current ->
            val form = current.form as? F ?: return@update current
            current.copy(form = form.edit())
        }
    }

    private fun submit() {
        when (val form = mutable.value.form) {
            is AccountForm.Email -> sendLink(form)
            is AccountForm.Password -> changePassword(form)
            is AccountForm.Delete -> deleteAccount(form)
            null -> Unit
        }
    }

    private fun sendLink(form: AccountForm.Email) {
        if (form.isBusy) return
        if (!form.canSubmit) {
            change<AccountForm.Email> { copy(wasSubmitted = true) }
            return
        }
        change<AccountForm.Email> { copy(isBusy = true, wasSubmitted = true, problem = null) }
        val address = form.email.trimWhiteSpace()
        toItsEnd {
            when (val answer = store.account.actions.changeEmail(email = address, password = form.password)) {
                is Answer.Ok -> change<AccountForm.Email> { copy(isBusy = false, sentTo = address, password = "") }

                is Answer.No -> change<AccountForm.Email> {
                    copy(isBusy = false, problem = answer.problem.message)
                }
            }
        }
    }

    private fun changePassword(form: AccountForm.Password) {
        if (form.isBusy) return
        if (!form.canSubmit) {
            change<AccountForm.Password> { copy(wasSubmitted = true) }
            return
        }
        change<AccountForm.Password> { copy(isBusy = true, wasSubmitted = true, problem = null) }
        toItsEnd {
            when (val answer = store.account.actions.changePassword(current = form.current, new = form.new)) {
                is Answer.Ok -> mutable.update { AccountSheetState(isPasswordChanged = true) }

                is Answer.No -> change<AccountForm.Password> {
                    copy(isBusy = false, problem = answer.problem.message)
                }
            }
        }
    }

    private fun deleteAccount(form: AccountForm.Delete) {
        if (!form.canSubmit) return
        change<AccountForm.Delete> { copy(isBusy = true, problem = null) }
        toItsEnd {
            when (val answer = store.account.actions.deleteAccount(form.password)) {
                is Answer.Ok -> mutable.update { it.copy(form = null) }

                is Answer.No -> change<AccountForm.Delete> {
                    copy(isBusy = false, problem = answer.problem.message)
                }
            }
        }
    }

    /** What was asked of the server is finished also when the page is left meanwhile. */
    private fun toItsEnd(work: suspend () -> Unit) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { work() } }
    }

    // Typing takes the server's last answer away.
    private fun AccountForm.typed(field: AccountField, text: String): AccountForm = when (this) {
        is AccountForm.Email -> when (field) {
            AccountField.EMAIL -> copy(email = text, problem = null)
            AccountField.PASSWORD -> copy(password = text, problem = null)
            AccountField.NEW_PASSWORD, AccountField.REPEATED_PASSWORD -> this
        }

        is AccountForm.Password -> when (field) {
            AccountField.PASSWORD -> copy(current = text, problem = null)
            AccountField.NEW_PASSWORD -> copy(new = text, problem = null)
            AccountField.REPEATED_PASSWORD -> copy(repeated = text, problem = null)
            AccountField.EMAIL -> this
        }

        is AccountForm.Delete -> if (field == AccountField.PASSWORD) copy(password = text, problem = null) else this
    }

    private fun AccountForm.left(field: AccountField): AccountForm = when {
        this is AccountForm.Email && field == AccountField.EMAIL -> copy(wasLeft = true)
        this is AccountForm.Password && field != AccountField.PASSWORD -> copy(wasLeft = true)
        else -> this
    }
}
