package com.habitspen.feature.tiles.habit

import androidx.compose.runtime.Immutable
import com.habitspen.core.model.Group
import com.habitspen.core.model.Routine
import com.habitspen.feature.tiles.editor.PermissionStep
import com.habitspen.feature.tiles.editor.SaveProblem
import com.habitspen.feature.tiles.navigation.EditorOutcome

/** What is open over the habit editor's form. */
internal enum class HabitOverlay {
    NONE,
    DISCARD,
    DELETE,
    NEW_GROUP,
}

/** The habit editor as it shows. */
@Immutable
internal data class HabitEditorState(
    /** False until the habits are loaded; nothing can be saved before. */
    val ready: Boolean = false,
    val isNew: Boolean = true,
    val draft: HabitDraft = HabitDraft(),
    val groups: List<Group> = emptyList(),
    /** Every Routine, in the order of the day. */
    val routines: List<Routine> = emptyList(),
    /** The habit's saved name, for the delete question. */
    val habitName: String = "",
    val archived: Boolean = false,
    val canSave: Boolean = false,
    /** True when closing would lose something. */
    val dirty: Boolean = false,
    val moreOpen: Boolean = false,
    val overlay: HabitOverlay = HabitOverlay.NONE,
    /** Set after saving, while Android asks about notifications; the outcome waits for the answer. */
    val permission: PermissionStep? = null,
    val problem: SaveProblem? = null,
    /** Set once the editor is done; the screen hands it on and clears it. */
    val outcome: EditorOutcome? = null,
)

/** What the person does in the habit editor. */
internal sealed interface HabitEditorEvent {
    /** A field changed. */
    class Edit(val change: HabitDraft.() -> HabitDraft) : HabitEditorEvent

    data object ToggleMore : HabitEditorEvent
    data object AskNewGroup : HabitEditorEvent
    data object AskDelete : HabitEditorEvent
    data object Save : HabitEditorEvent

    /** Cancel, Back, the scrim or a swipe down, while closing needs a question. */
    data object Close : HabitEditorEvent

    /** Closes the card or panel over the form. */
    data object CloseOverlay : HabitEditorEvent

    data object Discard : HabitEditorEvent
    data object Archive : HabitEditorEvent
    data object Delete : HabitEditorEvent
    data object PermissionShown : HabitEditorEvent
    class PermissionAnswered(val allowed: Boolean) : HabitEditorEvent
    data object OutcomeHandled : HabitEditorEvent
}
