package com.habitspen.feature.tiles.routine

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.Change
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.NewRoutine
import com.habitspen.core.data.RoutineEdit
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.reminders.Reminders
import com.habitspen.core.reminders.RingPreview
import com.habitspen.feature.tiles.editor.PermissionStep
import com.habitspen.feature.tiles.editor.saveProblem
import com.habitspen.feature.tiles.navigation.EditorOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private const val STOP_TIMEOUT_MS = 5_000L
private const val KEY_DRAFT = "draft"
private const val KEY_ORIGINAL = "original"
private const val KEY_ASKED = "asked"

/** The Routine editor (E-10 to E-18): one new Routine, or the Routine [routineId]. */
internal class RoutineEditorViewModel(
    private val store: HabitStore,
    private val reminders: Reminders,
    private val preview: RingPreview,
    private val routineId: RoutineId?,
    private val saved: SavedStateHandle,
) : ViewModel() {

    private data class Session(
        val draft: RoutineDraft? = null,
        /** The form as it opened; null until the Routine is loaded. */
        val original: RoutineDraft? = null,
        val moreOpen: Boolean = false,
        val overlay: RoutineOverlay = RoutineOverlay.NONE,
        val busy: Boolean = false,
        /** It has its outcome: while it slides away, no tap saves or closes a second time. */
        val finished: Boolean = false,
        val result: WriteResult<Routine>? = null,
        val outcome: EditorOutcome? = null,
        val permission: PermissionStep? = null,
        /** The outcome that waits for the answer about notifications. */
        val waiting: EditorOutcome? = null,
    )

    private val session = MutableStateFlow(Session(draft = restore(KEY_DRAFT), original = restore(KEY_ORIGINAL)))

    val state: StateFlow<RoutineEditorState> = combine(store.state, session, preview.playing, ::stateOf).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = stateOf(store.state.value, session.value, preview.playing.value),
    )

    init {
        if (saved.get<Boolean>(KEY_ASKED) == true) {
            // Android closed the app during the question: everything is saved already.
            finish(EditorOutcome.Closed)
        } else if (session.value.original == null) {
            viewModelScope.launch { open(store.state.filterIsInstance<StoreState.Ready>().first().snapshot) }
        }
    }

    fun onEvent(event: RoutineEditorEvent) {
        if (session.value.finished && !event.isAfterTheEnd()) return
        when (event) {
            is RoutineEditorEvent.Edit -> edit(event.change)

            is RoutineEditorEvent.PickSound -> {
                edit { copy(sound = event.sound) }
                preview.toggle(event.sound)
            }

            is RoutineEditorEvent.TrySound -> preview.toggle(event.sound)

            is RoutineEditorEvent.PickVibration -> {
                edit { copy(vibration = event.vibration) }
                preview.buzz(event.vibration)
            }

            RoutineEditorEvent.Paused -> preview.stop()

            RoutineEditorEvent.ToggleMore -> session.update { it.copy(moreOpen = !it.moreOpen) }

            RoutineEditorEvent.AskDelete -> show(RoutineOverlay.DELETE)

            RoutineEditorEvent.CloseOverlay -> show(RoutineOverlay.NONE)

            RoutineEditorEvent.Save -> save()

            RoutineEditorEvent.Close -> close()

            RoutineEditorEvent.Discard -> finish(EditorOutcome.Closed)

            RoutineEditorEvent.Delete -> delete()

            RoutineEditorEvent.PermissionShown -> session.update { it.copy(permission = PermissionStep.SHOWN) }

            is RoutineEditorEvent.PermissionAnswered -> answered(event.allowed)

            RoutineEditorEvent.OutcomeHandled -> session.update { it.copy(outcome = null) }
        }
    }

    override fun onCleared() {
        preview.stop()
    }

    private fun open(snapshot: Snapshot) {
        val routine = routineId?.let { id -> snapshot.routines.firstOrNull { it.id == id } }
        if (routineId != null && routine == null) {
            finish(EditorOutcome.Closed)
            return
        }
        val original = routine?.toDraft(snapshot.habits.filter { routine.id in it.routineIds }) ?: RoutineDraft()
        session.update { it.copy(original = original, draft = original) }
        keep()
    }

    private fun edit(change: RoutineDraft.() -> RoutineDraft) {
        session.update { it.copy(draft = it.draft?.change(), result = null) }
        if (session.value.draft?.ringing != true) preview.stop()
        keep()
    }

    private fun show(overlay: RoutineOverlay) {
        session.update { it.copy(overlay = overlay) }
    }

    private fun close() {
        val now = current()
        when {
            now.overlay != RoutineOverlay.NONE -> show(RoutineOverlay.NONE)
            now.dirty -> show(RoutineOverlay.DISCARD)
            else -> finish(EditorOutcome.Closed)
        }
    }

    private fun finish(outcome: EditorOutcome) {
        session.update { it.copy(outcome = outcome, overlay = RoutineOverlay.NONE, finished = true) }
    }

    /** It is saved: leaves at once, or after the question about notifications if there is one to ask. */
    private fun leave(outcome: EditorOutcome, rings: Boolean) {
        if (!rings || !reminders.shouldAsk()) return finish(outcome)
        saved[KEY_ASKED] = true
        session.update { it.copy(permission = PermissionStep.WANTED, waiting = outcome, finished = true) }
    }

    private fun answered(allowed: Boolean) {
        val outcome = session.value.waiting ?: return
        reminders.answered(allowed)
        session.update { it.copy(permission = null, waiting = null) }
        finish(outcome)
    }

    private fun save() {
        val now = current()
        if (!now.canSave) return
        val draft = now.draft
        val name = draft.name.trimWhiteSpace()
        val habits = draft.habitIds.mapTo(LinkedHashSet(), ::HabitId)
        val rings = now.ringsAs(draft) && !(session.value.original?.let(now::ringsAs) == true && routineId != null)
        write(rings) {
            if (routineId == null) {
                store.routines.add(new = draft.toNewRoutine(), habits = habits) to EditorOutcome.RoutineAdded(name)
            } else {
                store.routines.save(id = routineId, edit = draft.toEdit(), habits = habits) to
                    EditorOutcome.RoutineSaved
            }
        }
    }

    private fun delete() {
        val id = routineId ?: return
        val name = current().routineName
        show(RoutineOverlay.NONE)
        write { store.routines.delete(id) to EditorOutcome.RoutineDeleted(name) }
    }

    private fun write(rings: Boolean = false, block: suspend () -> Pair<WriteResult<Routine>, EditorOutcome>) {
        if (session.value.busy) return
        preview.stop()
        session.update { it.copy(busy = true, result = null) }
        viewModelScope.launch {
            val (result, onSaved) = block()
            session.update { it.copy(busy = false, result = result) }
            when (result) {
                is WriteResult.Saved -> leave(outcome = onSaved, rings = rings)
                WriteResult.Gone -> finish(EditorOutcome.Closed)
                is WriteResult.Refused, is WriteResult.Failed -> Unit
            }
        }
    }

    private fun current(): RoutineEditorState =
        stateOf(storeState = store.state.value, session = session.value, playing = preview.playing.value)

    private fun stateOf(storeState: StoreState, session: Session, playing: RoutineSound?): RoutineEditorState {
        val snapshot = (storeState as? StoreState.Ready)?.snapshot
        val opened = session.original
        val typed = session.draft
        if (snapshot == null || opened == null || typed == null) {
            return RoutineEditorState(isNew = routineId == null, outcome = session.outcome)
        }
        val draft = typed.without(snapshot.habits)
        val original = opened.without(snapshot.habits)
        val dirty = if (routineId == null) draft.name.trimWhiteSpace().isNotEmpty() else !draft.matches(original)
        return RoutineEditorState(
            ready = true,
            isNew = routineId == null,
            draft = draft,
            habits = snapshot.habits.filterNot { it.isArchived },
            routineName = snapshot.routines.firstOrNull { it.id == routineId }?.name ?: original.name,
            canSave = dirty && draft.isValid() && !session.busy && !session.finished,
            dirty = dirty,
            moreOpen = session.moreOpen,
            overlay = session.overlay,
            playing = playing,
            permission = session.permission,
            problem = session.result?.saveProblem(),
            outcome = session.outcome,
        )
    }

    private fun restore(key: String): RoutineDraft? =
        saved.get<String>(key)?.let { Json.decodeFromString<RoutineDraft>(it) }

    private fun keep() {
        session.value.draft?.let { saved[KEY_DRAFT] = Json.encodeToString(it) }
        session.value.original?.let { saved[KEY_ORIGINAL] = Json.encodeToString(it) }
    }
}

/** What may still come while the editor is on its way out. */
private fun RoutineEditorEvent.isAfterTheEnd(): Boolean = this is RoutineEditorEvent.PermissionAnswered ||
    this == RoutineEditorEvent.PermissionShown ||
    this == RoutineEditorEvent.OutcomeHandled

/** Whether a Routine saved as [draft] rings: a time, a day and an active habit. */
private fun RoutineEditorState.ringsAs(draft: RoutineDraft): Boolean =
    draft.ringing && habits.any { it.id.value in draft.habitIds }

private fun RoutineDraft.toNewRoutine(): NewRoutine = NewRoutine(
    name = name,
    color = color,
    time = time,
    icon = IconKey(icon),
    ringDays = days,
    sound = sound,
    vibration = vibration,
)

/** Without a start time the stored days, sound and vibration stay as they are. */
private fun RoutineDraft.toEdit(): RoutineEdit = RoutineEdit(
    name = name,
    color = color,
    time = Change(time),
    icon = IconKey(icon),
    ringDays = if (hasTime) days else null,
    sound = if (hasTime) sound else null,
    vibration = if (hasTime) vibration else null,
)
