package com.habitspen.feature.tiles.routine

import androidx.compose.runtime.Immutable
import com.habitspen.core.model.Habit
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineVibration
import com.habitspen.feature.tiles.editor.PermissionStep
import com.habitspen.feature.tiles.editor.SaveProblem
import com.habitspen.feature.tiles.navigation.EditorOutcome

/** What is open over the Routine editor's form. */
internal enum class RoutineOverlay {
    NONE,
    DISCARD,
    DELETE,
}

/** The Routine editor as it shows. */
@Immutable
internal data class RoutineEditorState(
    val ready: Boolean = false,
    val isNew: Boolean = true,
    val draft: RoutineDraft = RoutineDraft(),
    /** The habits that can be picked: every active one, in Habit order. */
    val habits: List<Habit> = emptyList(),
    /** The Routine's saved name, for the delete question. */
    val routineName: String = "",
    val canSave: Boolean = false,
    val dirty: Boolean = false,
    val moreOpen: Boolean = false,
    val overlay: RoutineOverlay = RoutineOverlay.NONE,
    /** The sound that plays right now. */
    val playing: RoutineSound? = null,
    /** Set after saving, while Android asks about notifications; the outcome waits for the answer. */
    val permission: PermissionStep? = null,
    val problem: SaveProblem? = null,
    val outcome: EditorOutcome? = null,
)

/** What the person does in the Routine editor. */
internal sealed interface RoutineEditorEvent {
    /** A field changed. */
    class Edit(val change: RoutineDraft.() -> RoutineDraft) : RoutineEditorEvent

    /** A tap on a sound's row: chooses it and plays it, or stops it if it plays. */
    class PickSound(val sound: RoutineSound) : RoutineEditorEvent

    /** Plays or stops a sound without choosing it. */
    class TrySound(val sound: RoutineSound) : RoutineEditorEvent

    /** Chooses a vibration and buzzes it, also the one chosen already. */
    class PickVibration(val vibration: RoutineVibration) : RoutineEditorEvent

    /** The editor isn't in front any more. */
    data object Paused : RoutineEditorEvent

    data object ToggleMore : RoutineEditorEvent
    data object AskDelete : RoutineEditorEvent
    data object Save : RoutineEditorEvent
    data object Close : RoutineEditorEvent
    data object CloseOverlay : RoutineEditorEvent
    data object Discard : RoutineEditorEvent
    data object Delete : RoutineEditorEvent
    data object PermissionShown : RoutineEditorEvent
    class PermissionAnswered(val allowed: Boolean) : RoutineEditorEvent
    data object OutcomeHandled : RoutineEditorEvent
}
