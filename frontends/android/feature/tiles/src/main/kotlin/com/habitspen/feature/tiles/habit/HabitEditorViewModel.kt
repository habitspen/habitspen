package com.habitspen.feature.tiles.habit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.Change
import com.habitspen.core.data.HabitEdit
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.domain.routine.inDayOrder
import com.habitspen.core.domain.routine.rings
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.reminders.Reminders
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
import java.time.Clock
import java.time.LocalDate

private const val STOP_TIMEOUT_MS = 5_000L
private const val KEY_DRAFT = "draft"
private const val KEY_ORIGINAL = "original"
private const val KEY_ASKED = "asked"

/** The habit editor (E-01 to E-09): one new habit, or the habit [habitId]. */
internal class HabitEditorViewModel(
    private val store: HabitStore,
    private val clock: Clock,
    private val reminders: Reminders,
    private val habitId: HabitId?,
    private val saved: SavedStateHandle,
) : ViewModel() {

    /** What this editor holds beside the saved data. */
    private data class Session(
        val draft: HabitDraft? = null,
        /** The form as it opened; null until the habit is loaded. */
        val original: HabitDraft? = null,
        val moreOpen: Boolean = false,
        val overlay: HabitOverlay = HabitOverlay.NONE,
        val busy: Boolean = false,
        /** It has its outcome: while it slides away, no tap saves or closes a second time. */
        val finished: Boolean = false,
        val result: WriteResult<Habit>? = null,
        val outcome: EditorOutcome? = null,
        val permission: PermissionStep? = null,
        /** The outcome that waits for the answer about notifications. */
        val waiting: EditorOutcome? = null,
    )

    private val session = MutableStateFlow(Session(draft = restore(KEY_DRAFT), original = restore(KEY_ORIGINAL)))

    val state: StateFlow<HabitEditorState> = combine(store.state, session, ::stateOf).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = stateOf(store.state.value, session.value),
    )

    init {
        if (saved.get<Boolean>(KEY_ASKED) == true) {
            // Android closed the app during the question: everything is saved already.
            finish(EditorOutcome.Closed)
        } else if (session.value.original == null) {
            viewModelScope.launch { open(store.state.filterIsInstance<StoreState.Ready>().first().snapshot) }
        }
    }

    fun onEvent(event: HabitEditorEvent) {
        if (session.value.finished && !event.isAfterTheEnd()) return
        when (event) {
            is HabitEditorEvent.Edit -> edit(event.change)
            HabitEditorEvent.ToggleMore -> session.update { it.copy(moreOpen = !it.moreOpen) }
            HabitEditorEvent.AskNewGroup -> show(HabitOverlay.NEW_GROUP)
            HabitEditorEvent.AskDelete -> show(HabitOverlay.DELETE)
            HabitEditorEvent.CloseOverlay -> show(HabitOverlay.NONE)
            HabitEditorEvent.Save -> save()
            HabitEditorEvent.Close -> close()
            HabitEditorEvent.Discard -> finish(EditorOutcome.Closed)
            HabitEditorEvent.Archive -> archive()
            HabitEditorEvent.Delete -> delete()
            HabitEditorEvent.PermissionShown -> session.update { it.copy(permission = PermissionStep.SHOWN) }
            is HabitEditorEvent.PermissionAnswered -> answered(event.allowed)
            HabitEditorEvent.OutcomeHandled -> session.update { it.copy(outcome = null) }
        }
    }

    private fun open(snapshot: Snapshot) {
        val habit = habitId?.let { id -> snapshot.habits.firstOrNull { it.id == id } }
        if (habitId != null && habit == null) {
            finish(EditorOutcome.Closed)
            return
        }
        val original = habit?.toDraft() ?: HabitDraft()
        session.update { it.copy(original = original, draft = original) }
        keep()
    }

    private fun edit(change: HabitDraft.() -> HabitDraft) {
        session.update { it.copy(draft = it.draft?.change(), result = null) }
        keep()
    }

    private fun show(overlay: HabitOverlay) {
        session.update { it.copy(overlay = overlay) }
    }

    private fun close() {
        val now = current()
        when {
            now.overlay != HabitOverlay.NONE -> show(HabitOverlay.NONE)
            now.dirty -> show(HabitOverlay.DISCARD)
            else -> finish(EditorOutcome.Closed)
        }
    }

    private fun finish(outcome: EditorOutcome) {
        session.update { it.copy(outcome = outcome, overlay = HabitOverlay.NONE, finished = true) }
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
        if (!now.canSave || session.value.busy) return
        val draft = now.draft
        val name = draft.name.trimWhiteSpace()
        write(rings = draft.newlyRings(before = session.value.original.takeIf { habitId != null }, now.routines)) {
            val result = if (habitId == null) {
                store.habits.add(new = draft.toNewHabit(LocalDate.now(clock)), newGroup = draft.newGroup)
            } else {
                store.habits.save(
                    id = habitId,
                    edit = draft.toEdit(),
                    today = LocalDate.now(clock),
                    newGroup = draft.newGroup,
                )
            }
            result to if (habitId == null) EditorOutcome.HabitAdded(name) else EditorOutcome.HabitSaved
        }
    }

    private fun archive() {
        val id = habitId ?: return
        write {
            val result = store.habits.archive(id = id, today = LocalDate.now(clock))
            result to EditorOutcome.HabitArchived(habit = id, name = current().habitName)
        }
    }

    private fun delete() {
        val id = habitId ?: return
        val name = current().habitName
        show(HabitOverlay.NONE)
        write { store.habits.delete(id) to EditorOutcome.HabitDeleted(name) }
    }

    /** Runs one write at a time and leaves when it saved, or when the habit is already gone. */
    private fun write(rings: Boolean = false, block: suspend () -> Pair<WriteResult<Habit>, EditorOutcome>) {
        if (session.value.busy) return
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

    private fun current(): HabitEditorState = stateOf(store.state.value, session.value)

    private fun stateOf(storeState: StoreState, session: Session): HabitEditorState {
        val snapshot = (storeState as? StoreState.Ready)?.snapshot
        val opened = session.original
        val typed = session.draft
        if (snapshot == null || opened == null || typed == null) {
            return HabitEditorState(isNew = habitId == null, outcome = session.outcome)
        }
        val draft = typed.without(routines = snapshot.routines, groups = snapshot.groups)
        val original = opened.without(routines = snapshot.routines, groups = snapshot.groups)
        val habit = habitId?.let { id -> snapshot.habits.firstOrNull { it.id == id } }
        val dirty = if (habitId == null) draft.name.trimWhiteSpace().isNotEmpty() else !draft.matches(original)
        return HabitEditorState(
            ready = true,
            isNew = habitId == null,
            draft = draft,
            groups = snapshot.groups,
            routines = inDayOrder(snapshot.routines),
            habitName = habit?.name ?: original.name,
            archived = habit?.isArchived == true,
            canSave = dirty && draft.isValid() && !session.busy && !session.finished,
            dirty = dirty,
            moreOpen = session.moreOpen,
            overlay = session.overlay,
            permission = session.permission,
            problem = session.result?.saveProblem(),
            outcome = session.outcome,
        )
    }

    private fun restore(key: String): HabitDraft? = saved.get<String>(
        key,
    )?.let { Json.decodeFromString<HabitDraft>(it) }

    private fun keep() {
        session.value.draft?.let { saved[KEY_DRAFT] = Json.encodeToString(it) }
        session.value.original?.let { saved[KEY_ORIGINAL] = Json.encodeToString(it) }
    }
}

/** What may still come while the editor is on its way out. */
private fun HabitEditorEvent.isAfterTheEnd(): Boolean = this is HabitEditorEvent.PermissionAnswered ||
    this == HabitEditorEvent.PermissionShown ||
    this == HabitEditorEvent.OutcomeHandled

/** Whether saving this makes the habit ring in a way it didn't [before] (stage-d-reminders.md §5.1). */
private fun HabitDraft.newlyRings(before: HabitDraft?, routines: List<Routine>): Boolean {
    val joined = routineIds - before?.routineIds.orEmpty().toSet()
    return (reminder && before?.reminder != true) || routines.any { it.id.value in joined && it.rings }
}

private fun HabitDraft.toNewHabit(today: LocalDate): NewHabit = NewHabit(
    name = name,
    kind = kind,
    weekdays = days,
    startDate = today,
    importance = importance,
    description = description,
    reminderTime = reminderTime,
    color = color,
    icon = IconKey(icon),
    tileSize = TileSize.WIDE,
    routineIds = routineIds.map(::RoutineId),
    groupId = groupId?.let(::GroupId),
)

private fun HabitDraft.toEdit(): HabitEdit = HabitEdit(
    name = name,
    description = description,
    importance = importance,
    weekdays = days,
    reminderTime = Change(reminderTime),
    color = color,
    icon = IconKey(icon),
    routineIds = routineIds.map(::RoutineId),
    groupId = Change(groupId?.let(::GroupId)),
)
