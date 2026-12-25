package com.habitspen.feature.settings.notifications

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.StoreState
import com.habitspen.core.domain.routine.planReminders
import com.habitspen.core.reminders.Reminders
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val STOP_TIMEOUT_MS = 5_000L

/** What the phone does with reminders right now. */
internal enum class ReminderCard {
    CHECKING,

    /** Android shows none of the app's notifications. */
    OFF,

    /** They come, up to an hour late. */
    LATE,
    ON,
}

/** The page **Notifications** as it shows. */
@Immutable
internal data class NotificationsUiState(
    val card: ReminderCard = ReminderCard.CHECKING,
    /** After a no, Android's own page is the way. */
    val canOpenSettings: Boolean = false,
    /** Reminders over Android's limit. */
    val skipped: Int = 0,
    /** Null until the habits are loaded. */
    val rows: List<RingRow>? = null,
)

/** What happens on the page **Notifications**. */
internal sealed interface NotificationsEvent {
    /** The page came to the front: opened, or back from Android's settings. */
    data object Shown : NotificationsEvent

    /** The answer to Android's question about notifications. */
    class Answered(val allowed: Boolean) : NotificationsEvent
}

/** The state of Settings › Notifications (ST-04). */
internal class NotificationsViewModel(
    store: HabitStore,
    private val reminders: Reminders,
    default: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private class Rings(val rows: List<RingRow>?, val skipped: Int)

    /** What Android said last. */
    private class Phone(val card: ReminderCard, val wasDenied: Boolean)

    private val phone = MutableStateFlow(Phone(ReminderCard.CHECKING, reminders.wasDenied))

    private val rings = store.state
        .filterIsInstance<StoreState.Ready>()
        .map { it.snapshot }
        .distinctUntilChanged { old, new -> old.habits === new.habits && old.routines === new.routines }
        .map {
            Rings(
                rows = whatRings(habits = it.habits, routines = it.routines),
                skipped = planReminders(habits = it.habits, routines = it.routines).skipped,
            )
        }
        .flowOn(default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = Rings(rows = null, skipped = 0),
        )

    val state: StateFlow<NotificationsUiState> = combine(phone, rings) { phone, rings ->
        NotificationsUiState(
            card = phone.card,
            canOpenSettings = phone.wasDenied,
            skipped = rings.skipped,
            rows = rings.rows,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = NotificationsUiState(),
    )

    fun onEvent(event: NotificationsEvent) {
        if (event is NotificationsEvent.Answered) reminders.answered(event.allowed)
        look()
    }

    private fun look() {
        viewModelScope.launch {
            val status = reminders.status()
            val card = when {
                !status.isAllowed -> ReminderCard.OFF
                !status.isOnTime -> ReminderCard.LATE
                else -> ReminderCard.ON
            }
            phone.value = Phone(card, reminders.wasDenied)
        }
    }
}
