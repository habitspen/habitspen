package com.habitspen.feature.settings.privacy

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.AccountEvent
import com.habitspen.core.data.HabitStore
import com.habitspen.core.model.dateTimeShort
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock

/** How many the card shows; one more is asked for, to know whether there is more. */
private const val SHOWN = 5
private const val PAGE = 50

/** One thing that happened in the account, as its row shows it. */
@Immutable
internal data class EventRow(
    val id: Long,
    /** The server's name for the kind of thing, for its icon. */
    val kind: String,
    val title: String,
    /** When and from where, such as `Dec 25, 14:05 · Pixel 7 · 203.0.113.9`. */
    val line: String,
    val isThisOne: Boolean,
)

/** The whole list, in its sheet. */
@Immutable
internal data class ActivitySheetState(
    val rows: List<EventRow> = emptyList(),
    val hasMore: Boolean = true,
    val isBusy: Boolean = true,
    val problem: Fetched.Failed? = null,
)

@Immutable
internal data class ActivityUiState(
    val card: Fetched<List<EventRow>> = Fetched.Loading,
    /** Whether **Show all activity** has more to show than the card. */
    val hasMore: Boolean = false,
    /** Null while the sheet is shut. */
    val sheet: ActivitySheetState? = null,
)

internal sealed interface ActivityEvent {
    /** Asks for the newest again: **Try again**, or a device was signed out. */
    data object Reload : ActivityEvent

    data object ShowAll : ActivityEvent

    data object Close : ActivityEvent

    /** **Show older**, or **Try again** in the sheet. */
    data object ShowOlder : ActivityEvent
}

/** **Recent activity** of an account (ST-05). */
internal class ActivityViewModel(private val store: HabitStore, private val clock: Clock) : ViewModel() {

    private val mutable = MutableStateFlow(ActivityUiState())

    val state: StateFlow<ActivityUiState> = mutable.asStateFlow()

    private var paging: Job? = null

    init {
        newest()
    }

    fun onEvent(event: ActivityEvent) {
        when (event) {
            ActivityEvent.Reload -> newest()

            ActivityEvent.ShowAll -> {
                mutable.update { it.copy(sheet = ActivitySheetState()) }
                older()
            }

            ActivityEvent.Close -> {
                paging?.cancel()
                mutable.update { it.copy(sheet = null) }
            }

            ActivityEvent.ShowOlder -> if (mutable.value.sheet?.isBusy == false) older()
        }
    }

    private fun newest() {
        viewModelScope.launch {
            var more = false
            val card = store.account.actions.activity(offset = 0, limit = SHOWN + 1).fetched { page ->
                more = page.items.size > SHOWN
                page.items.take(SHOWN).map(::row)
            }
            mutable.update { it.copy(card = card, hasMore = more) }
        }
    }

    private fun older() {
        val had = mutable.value.sheet?.rows.orEmpty()
        mutable.update { it.copy(sheet = it.sheet?.copy(isBusy = true, problem = null)) }
        paging = viewModelScope.launch {
            var hasMore = true
            val answer = store.account.actions.activity(offset = had.size, limit = PAGE).fetched { page ->
                hasMore = page.hasMore
                page.items.map(::row)
            }
            mutable.update { current ->
                val sheet = current.sheet ?: return@update current
                val next = when (answer) {
                    is Fetched.Have -> ActivitySheetState(had + answer.value, hasMore = hasMore, isBusy = false)
                    is Fetched.Failed -> sheet.copy(isBusy = false, problem = answer)
                    Fetched.Loading -> sheet
                }
                current.copy(sheet = next)
            }
        }
    }

    private fun row(event: AccountEvent): EventRow = EventRow(
        id = event.id,
        kind = event.kind,
        title = event.title,
        line = listOf(dateTimeShort(event.at, clock), event.device, event.ip)
            .filter { it.isNotEmpty() }
            .joinToString(" · "),
        isThisOne = event.isThisPhone,
    )
}
