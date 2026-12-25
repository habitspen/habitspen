package com.habitspen.feature.settings.ai

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.AiConnection
import com.habitspen.core.data.AiRight
import com.habitspen.core.data.Answer
import com.habitspen.core.data.HabitStore
import com.habitspen.core.model.DEFAULT_SERVER
import com.habitspen.core.model.dateTimeShort
import com.habitspen.core.model.timeAgo
import com.habitspen.feature.settings.privacy.Fetched
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock

private const val LIMIT = 20

/** One connected app or access key as its card shows it. */
@Immutable
internal data class ConnectionRow(
    val id: String,
    val name: String,
    /** True for an app that signed in, false for an access key. */
    val isApp: Boolean,
    /** The first letters of its key. */
    val keyStart: String,
    /** When it was made, such as `Dec 25, 14:05`. */
    val created: String,
    /** How long ago it was last here; null if it never was. */
    val lastUsedAgo: String?,
    val rights: Set<AiRight>,
)

/** What a tap came to; said once. */
@Immutable
internal sealed interface AiNotice {
    data object PermissionsSaved : AiNotice

    data class Revoked(val name: String) : AiNotice

    data class Failed(val message: String) : AiNotice
}

@Immutable
internal data class AiUiState(
    /** The address an AI is given. */
    val serverUrl: String = "$DEFAULT_SERVER/mcp",
    val limit: Int = LIMIT,
    val connections: Fetched<List<ConnectionRow>> = Fetched.Loading,
    val isLoading: Boolean = false,
    /** The one **Revoke** is asking about. */
    val asking: ConnectionRow? = null,
    val notice: AiNotice? = null,
)

internal sealed interface AiEvent {
    data object Retry : AiEvent

    data class Turn(val id: String, val right: AiRight, val isOn: Boolean) : AiEvent

    data class AskRevoke(val id: String) : AiEvent

    data object Keep : AiEvent

    data object Revoke : AiEvent

    /** A key was just made: it goes to the top of the list. */
    data class Made(val connection: AiConnection) : AiEvent

    data object NoticeShown : AiEvent
}

/** **AI & MCP** of an account: what is connected, what each may do, and ending one (ST-07). */
internal class AiViewModel(private val store: HabitStore, private val clock: Clock) : ViewModel() {

    private val mutable = MutableStateFlow(AiUiState())

    val state: StateFlow<AiUiState> = mutable.asStateFlow()

    /** What the server last said is connected. */
    private var held: List<AiConnection> = emptyList()

    /** Switches moved and not yet answered, in the order they were moved. */
    private val moved = mutableListOf<AiEvent.Turn>()

    /** The last change on its way; the next one waits for it, so they arrive in order. */
    private var sending: Job? = null

    init {
        load()
    }

    fun onEvent(event: AiEvent) {
        when (event) {
            AiEvent.Retry -> load()
            is AiEvent.Turn -> turn(event)
            is AiEvent.AskRevoke -> mutable.update { it.copy(asking = row(event.id)) }
            AiEvent.Keep -> mutable.update { it.copy(asking = null) }
            AiEvent.Revoke -> revoke()
            is AiEvent.Made -> add(event.connection)
            AiEvent.NoticeShown -> mutable.update { it.copy(notice = null) }
        }
    }

    private fun load() {
        if (mutable.value.isLoading) return
        mutable.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            when (val answer = store.account.actions.connections()) {
                is Answer.Ok -> {
                    held = answer.value.items
                    mutable.update {
                        it.copy(
                            serverUrl = answer.value.serverUrl,
                            limit = answer.value.limit,
                            connections = Fetched.Have(rows()),
                            isLoading = false,
                        )
                    }
                }

                is Answer.No -> mutable.update {
                    val problem = answer.problem
                    it.copy(connections = Fetched.Failed(problem.message, problem.offline), isLoading = false)
                }
            }
        }
    }

    /** The switch moves at once; the server is told of this one change only. */
    private fun turn(change: AiEvent.Turn) {
        moved += change
        show()
        val before = sending
        sending = viewModelScope.launch {
            before?.join()
            val answer = store.account.actions.setPermission(change.id, change.right, change.isOn)
            moved.removeAt(moved.indexOfFirst { it === change })
            val notice = when (answer) {
                is Answer.Ok -> {
                    held = held.map { if (it.id == answer.value.id) answer.value else it }
                    AiNotice.PermissionsSaved
                }

                is Answer.No -> AiNotice.Failed(answer.problem.message)
            }
            show(notice)
        }
    }

    private fun revoke() {
        val asked = mutable.value.asking ?: return
        mutable.update { it.copy(asking = null) }
        viewModelScope.launch {
            val notice = when (val answer = store.account.actions.revoke(asked.id)) {
                is Answer.Ok -> {
                    held = held.filterNot { it.id == asked.id }
                    AiNotice.Revoked(asked.name)
                }

                is Answer.No -> AiNotice.Failed(answer.problem.message)
            }
            show(notice)
        }
    }

    private fun add(connection: AiConnection) {
        if (held.any { it.id == connection.id }) return
        held = listOf(connection) + held
        show()
    }

    /** Draws [held] with the switches still on their way, and says [notice] if there is one. */
    private fun show(notice: AiNotice? = null) {
        mutable.update {
            val connections = if (it.connections is Fetched.Have) Fetched.Have(rows()) else it.connections
            it.copy(connections = connections, notice = notice ?: it.notice)
        }
    }

    private fun row(id: String): ConnectionRow? = rows().firstOrNull { it.id == id }

    private fun rows(): List<ConnectionRow> = held.map { connection ->
        var rights = connection.rights
        moved.filter { it.id == connection.id }.forEach {
            rights = if (it.isOn) rights + it.right else rights - it.right
        }
        ConnectionRow(
            id = connection.id,
            name = connection.name,
            isApp = connection.isApp,
            keyStart = connection.keyStart,
            created = dateTimeShort(connection.createdAt, clock),
            lastUsedAgo = connection.lastUsedAt?.let { timeAgo(it, clock) },
            rights = rights,
        )
    }
}
