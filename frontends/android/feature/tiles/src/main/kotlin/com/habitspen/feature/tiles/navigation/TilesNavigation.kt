package com.habitspen.feature.tiles.navigation

import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.habitspen.core.data.HabitStore
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.RoutineId
import com.habitspen.core.reminders.Reminders
import com.habitspen.core.reminders.RingPreview
import com.habitspen.feature.tiles.habit.HabitEditorScreen
import com.habitspen.feature.tiles.habit.HabitEditorViewModel
import com.habitspen.feature.tiles.routine.RoutineEditorScreen
import com.habitspen.feature.tiles.routine.RoutineEditorViewModel
import kotlinx.serialization.Serializable
import java.time.Clock

/** The screens the Tiles feature puts on the back stack (ADR 0005). */
public sealed interface TilesKey : NavKey

/** The habit editor: a new habit, or the one with [habitId]. */
@Serializable
public data class HabitEditorKey(
    /** Habit to edit, or null for a new one. */
    val habitId: String? = null,
    /** False when the editor was opened from the habit's page, which already shows its history. */
    val showsHistory: Boolean = true,
) : TilesKey

/** The Routine editor: a new Routine, or the one with [routineId]. */
@Serializable
public data class RoutineEditorKey(
    /** Routine to edit, or null for a new one. */
    val routineId: String? = null,
) : TilesKey

/** How an editor was left, for the app to close it and say what happened (stage-b.md §5.2). */
public sealed interface EditorOutcome {
    /** Closed without saving. */
    public data object Closed : EditorOutcome

    /** A new habit was saved. */
    public data class HabitAdded(
        /** Its name. */
        val name: String,
    ) : EditorOutcome

    /** Changes to a habit were saved. */
    public data object HabitSaved : EditorOutcome

    /** A habit was archived; the app offers Undo. */
    public data class HabitArchived(
        /** The archived habit. */
        val habit: HabitId,
        /** Its name. */
        val name: String,
    ) : EditorOutcome

    /** A habit was deleted. */
    public data class HabitDeleted(
        /** Its name. */
        val name: String,
    ) : EditorOutcome

    /** A new Routine was saved. */
    public data class RoutineAdded(
        /** Its name. */
        val name: String,
    ) : EditorOutcome

    /** Changes to a Routine were saved. */
    public data object RoutineSaved : EditorOutcome

    /** A Routine was deleted. */
    public data class RoutineDeleted(
        /** Its name. */
        val name: String,
    ) : EditorOutcome
}

/** What the editors need to ask about notifications and to try a sound. */
public class Ringing(
    /** The app's reminders. */
    public val reminders: Reminders,
    /** Plays sounds and vibrations. */
    public val preview: RingPreview,
)

/**
 * The feature's entries. [sheet] marks them as sheets; [onDone] closes the editor on top and
 * [onHistory] opens a habit's page.
 */
public fun EntryProviderScope<NavKey>.tilesEntries(
    store: HabitStore,
    clock: Clock,
    ringing: Ringing,
    sheet: Map<String, Any>,
    onDone: (EditorOutcome) -> Unit,
    onHistory: (HabitId) -> Unit,
) {
    entry<HabitEditorKey>(metadata = sheet) { key ->
        val id = key.habitId?.let(::HabitId)
        val model = viewModel { HabitEditorViewModel(store, clock, ringing.reminders, id, createSavedStateHandle()) }
        val history: (() -> Unit)? = if (id != null && key.showsHistory) ({ onHistory(id) }) else null
        HabitEditorScreen(viewModel = model, onDone = onDone, onHistory = history)
    }
    entry<RoutineEditorKey>(metadata = sheet) { key ->
        val id = key.routineId?.let(::RoutineId)
        val model = viewModel {
            RoutineEditorViewModel(
                store,
                ringing.reminders,
                ringing.preview,
                id,
                createSavedStateHandle(),
            )
        }
        RoutineEditorScreen(viewModel = model, onDone = onDone)
    }
}
