package com.habitspen.feature.tiles

import com.habitspen.core.data.Snapshot
import com.habitspen.core.model.ColorKey
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.core.testingandroid.sampleSnapshot
import com.habitspen.feature.tiles.habit.HabitDraft
import com.habitspen.feature.tiles.habit.HabitEditorContent
import com.habitspen.feature.tiles.habit.HabitEditorState
import com.habitspen.feature.tiles.routine.RoutineDraft
import com.habitspen.feature.tiles.routine.RoutineEditorContent
import com.habitspen.feature.tiles.routine.RoutineEditorState
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Both editors in the four themes and at 2× text (stage-b.md §8). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class EditorScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private fun snapshot(): Snapshot {
        var snapshot: Snapshot? = null
        runTest(UnconfinedTestDispatcher()) { snapshot = sampleSnapshot(UnconfinedTestDispatcher(testScheduler)) }
        return checkNotNull(snapshot)
    }

    @Test
    public fun newHabit() {
        val state = HabitEditorState(
            ready = true,
            draft = HabitDraft(name = "Drink water", color = ColorKey.AQUA),
            canSave = true,
            dirty = true,
        )
        rule.captureMatrix(baseName = "b4_habit_new") {
            HabitEditorContent(state = state, onEvent = {}, onHistory = {})
        }
    }

    @Test
    public fun editRoutine() {
        val habits = snapshot().habits
        val state = RoutineEditorState(
            ready = true,
            isNew = false,
            draft = RoutineDraft(
                name = "Evening reset",
                hasEnd = true,
                habitIds = habits.take(2).map { it.id.value },
            ),
            habits = habits,
            routineName = "Evening reset",
        )
        rule.captureMatrix(baseName = "b4_routine_edit") {
            RoutineEditorContent(state = state, onEvent = {})
        }
    }
}
