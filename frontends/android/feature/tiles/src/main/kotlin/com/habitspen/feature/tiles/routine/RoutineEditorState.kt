package com.habitspen.feature.tiles.routine

import androidx.compose.runtime.Immutable
import com.habitspen.core.model.Habit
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
    val problem: SaveProblem? = null,
    val outcome: EditorOutcome? = null,
)

/** What the person does in the Routine editor. */
internal sealed interface RoutineEditorEvent {
    /** A field changed. */
    class Edit(val change: RoutineDraft.() -> RoutineDraft) : RoutineEditorEvent

    data object ToggleMore : RoutineEditorEvent
    data object AskDelete : RoutineEditorEvent
    data object Save : RoutineEditorEvent
    data object Close : RoutineEditorEvent
    data object CloseOverlay : RoutineEditorEvent
    data object Discard : RoutineEditorEvent
    data object Delete : RoutineEditorEvent
    data object OutcomeHandled : RoutineEditorEvent
}
