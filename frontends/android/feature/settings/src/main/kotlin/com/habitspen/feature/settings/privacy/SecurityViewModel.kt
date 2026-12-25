package com.habitspen.feature.settings.privacy

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.Answer
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.SignedInDevice
import com.habitspen.core.data.StoreState
import com.habitspen.core.model.timeAgo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock

private const val STOP_AFTER_MS = 5_000L

/** One signed-in device as its row shows it. */
@Immutable
internal data class DeviceRow(
    val id: String,
    val name: String,
    val isPhone: Boolean,
    /** How long ago it was last here, such as `5 minutes ago`. */
    val activeAgo: String,
    val isThisOne: Boolean,
)

/** What a tap came to; said once. */
@Immutable
internal sealed interface SecurityNotice {
    data class EmailsSet(val isOn: Boolean) : SecurityNotice

    data class DeviceSignedOut(val name: String) : SecurityNotice

    data class OthersSignedOut(val count: Int) : SecurityNotice

    /** [message] is why it didn't work. */
    data class Failed(val message: String) : SecurityNotice
}

@Immutable
internal data class SecurityUiState(
    /** Whether a new sign-in sends an email; null until the server was asked once. */
    val signInEmails: Boolean? = null,
    val isEmailsBusy: Boolean = false,
    val devices: Fetched<List<DeviceRow>> = Fetched.Loading,
    val isDevicesBusy: Boolean = false,
    /** Grows with each device that was signed out, so Recent activity is asked again. */
    val changes: Int = 0,
    val notice: SecurityNotice? = null,
)

internal sealed interface SecurityEvent {
    data class SetEmails(val isOn: Boolean) : SecurityEvent

    /** **Try again** beside the emails switch. */
    data object RetryEmails : SecurityEvent

    data object RetryDevices : SecurityEvent

    data class SignOutDevice(val id: String) : SecurityEvent

    data object SignOutOthers : SecurityEvent

    data object NoticeShown : SecurityEvent
}

/** **New sign-in emails** and **Signed-in devices** of an account (ST-05). */
internal class SecurityViewModel(private val store: HabitStore, private val clock: Clock) : ViewModel() {

    private val mutable = MutableStateFlow(SecurityUiState())

    val state: StateFlow<SecurityUiState> = combine(
        flow = store.state.filterIsInstance<StoreState.Ready>().map { it.snapshot.meta.signInEmails },
        flow2 = mutable,
    ) { emails, local -> local.copy(signInEmails = emails) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_AFTER_MS),
            SecurityUiState(signInEmails = stored()),
        )

    init {
        viewModelScope.launch { store.account.refresh() }
        devices(change = null)
    }

    fun onEvent(event: SecurityEvent) {
        when (event) {
            is SecurityEvent.SetEmails -> setEmails(event.isOn)
            SecurityEvent.RetryEmails -> retryEmails()
            SecurityEvent.RetryDevices -> devices(change = null)
            is SecurityEvent.SignOutDevice -> signOut(event.id)
            SecurityEvent.SignOutOthers -> signOutOthers()
            SecurityEvent.NoticeShown -> mutable.update { it.copy(notice = null) }
        }
    }

    private fun stored(): Boolean? = (store.state.value as? StoreState.Ready)?.snapshot?.meta?.signInEmails

    private fun setEmails(isOn: Boolean) {
        if (mutable.value.isEmailsBusy) return
        mutable.update { it.copy(isEmailsBusy = true) }
        viewModelScope.launch {
            val notice = when (val answer = store.account.actions.setSignInEmails(isOn)) {
                is Answer.Ok -> SecurityNotice.EmailsSet(isOn)
                is Answer.No -> SecurityNotice.Failed(answer.problem.message)
            }
            mutable.update { it.copy(isEmailsBusy = false, notice = notice) }
        }
    }

    private fun retryEmails() {
        if (mutable.value.isEmailsBusy) return
        mutable.update { it.copy(isEmailsBusy = true) }
        viewModelScope.launch {
            store.account.refresh()
            mutable.update { it.copy(isEmailsBusy = false) }
        }
    }

    private fun signOut(id: String) {
        val list = (mutable.value.devices as? Fetched.Have)?.value.orEmpty()
        val device = list.firstOrNull { it.id == id } ?: return
        devices(Change({ store.account.actions.signOutDevice(id) }, SecurityNotice.DeviceSignedOut(device.name)))
    }

    private fun signOutOthers() {
        val others = (mutable.value.devices as? Fetched.Have)?.value.orEmpty().count { !it.isThisOne }
        if (others == 0) return
        devices(Change({ store.account.actions.signOutOthers() }, SecurityNotice.OthersSignedOut(others)))
    }

    /** Something to ask of the server before the list is asked again, and what to say after. */
    private class Change(val ask: suspend () -> Answer<Unit>, val done: SecurityNotice)

    private fun devices(change: Change?) {
        if (mutable.value.isDevicesBusy) return
        mutable.update { it.copy(isDevicesBusy = true) }
        viewModelScope.launch {
            val refused = change?.ask?.invoke() as? Answer.No
            if (refused != null) {
                val failed = Fetched.Failed(refused.problem.message, refused.problem.offline)
                mutable.update { it.copy(devices = failed, isDevicesBusy = false) }
                return@launch
            }
            val list = store.account.actions.devices().fetched { rows(it) }
            mutable.update {
                it.copy(
                    devices = list,
                    isDevicesBusy = false,
                    changes = if (change == null) it.changes else it.changes + 1,
                    notice = change?.done ?: it.notice,
                )
            }
        }
    }

    /** This phone first, then by who was here last. */
    private fun rows(devices: List<SignedInDevice>): List<DeviceRow> = devices
        .sortedWith(compareByDescending<SignedInDevice> { it.isThisPhone }.thenByDescending { it.lastUsedAt })
        .map {
            DeviceRow(
                id = it.id,
                name = it.name,
                isPhone = it.platform == "android",
                activeAgo = timeAgo(it.lastUsedAt, clock),
                isThisOne = it.isThisPhone,
            )
        }
}
