package com.habitspen.feature.settings.ai

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.AiConnection
import com.habitspen.core.data.AiRight
import com.habitspen.core.data.Answer
import com.habitspen.core.data.HabitStore
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a new key may do until the switches are moved. */
private val AT_FIRST = setOf(AiRight.LOG_HABITS, AiRight.WRITE_HABITS)

/** A key that was just made. [secret] is shown this once and kept nowhere else. */
@Immutable
internal data class MadeKey(val connection: AiConnection, val secret: String) {
    override fun toString(): String = "MadeKey(${connection.id})"
}

/** The sheet **New access key**: first its form, then the key it made. */
@Immutable
internal data class NewKeyForm(
    val name: String = "",
    val rights: Set<AiRight> = AT_FIRST,
    val isBusy: Boolean = false,
    /** Why the key wasn't made. */
    val problem: String? = null,
    val made: MadeKey? = null,
) {
    val canCreate: Boolean
        get() = !isBusy && name.trimWhiteSpace().isNotEmpty()
}

@Immutable
internal data class NewKeyUiState(
    /** Null while the sheet is shut. */
    val form: NewKeyForm? = null,
)

internal sealed interface NewKeyEvent {
    data object Open : NewKeyEvent

    data object Close : NewKeyEvent

    data class Named(val name: String) : NewKeyEvent

    data class Turn(val right: AiRight, val isOn: Boolean) : NewKeyEvent

    data object Create : NewKeyEvent
}

/**
 * Makes one access key (ST-07). The key lives only here, in memory: never in the saved state, and it
 * is gone once the sheet closes.
 */
internal class NewKeyViewModel(private val store: HabitStore) : ViewModel() {

    private val mutable = MutableStateFlow(NewKeyUiState())

    val state: StateFlow<NewKeyUiState> = mutable.asStateFlow()

    fun onEvent(event: NewKeyEvent) {
        when (event) {
            NewKeyEvent.Open -> mutable.value = NewKeyUiState(NewKeyForm())

            // Closing while the server is asked would lose the key it is about to answer with.
            NewKeyEvent.Close -> mutable.update { if (it.form?.isBusy == true) it else NewKeyUiState() }

            is NewKeyEvent.Named -> change { it.copy(name = event.name) }

            is NewKeyEvent.Turn -> change {
                it.copy(rights = if (event.isOn) it.rights + event.right else it.rights - event.right)
            }

            NewKeyEvent.Create -> create()
        }
    }

    private fun change(to: (NewKeyForm) -> NewKeyForm) {
        mutable.update { state -> NewKeyUiState(state.form?.let(to)) }
    }

    private fun create() {
        val form = mutable.value.form ?: return
        if (!form.canCreate) return
        change { it.copy(isBusy = true, problem = null) }
        viewModelScope.launch {
            val answer = store.account.actions.createKey(form.name.trimWhiteSpace(), form.rights)
            change {
                when (answer) {
                    is Answer.Ok -> it.copy(
                        isBusy = false,
                        made = MadeKey(answer.value.connection, answer.value.secret),
                    )

                    is Answer.No -> it.copy(isBusy = false, problem = answer.problem.message)
                }
            }
        }
    }
}
