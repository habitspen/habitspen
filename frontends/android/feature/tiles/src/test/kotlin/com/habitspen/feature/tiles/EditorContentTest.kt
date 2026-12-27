package com.habitspen.feature.tiles

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.core.ui.LocalSheetGuard
import com.habitspen.core.ui.SheetGuard
import com.habitspen.feature.tiles.habit.HabitDraft
import com.habitspen.feature.tiles.habit.HabitEditorContent
import com.habitspen.feature.tiles.habit.HabitEditorEvent
import com.habitspen.feature.tiles.habit.HabitEditorState
import com.habitspen.feature.tiles.routine.RoutineEditorContent
import com.habitspen.feature.tiles.routine.RoutineEditorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val KEYBOARD_PX = 600
private const val TAP_Y_PX = 10f

/** An editor inside its sheet: the guard against losing what was typed, and the keyboard. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class EditorContentTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<HabitEditorEvent>()
    private var dismissed = 0
    private var keyboard: (Int) -> Unit = {}

    private val typed = HabitEditorState(ready = true, draft = HabitDraft(name = "Walk"), dirty = true, canSave = true)

    private fun show(state: HabitEditorState) {
        val guard = SheetGuard()
        rule.compose.setContent {
            val view = LocalView.current
            keyboard = { height ->
                val insets = WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
                    .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
                    .build()
                ViewCompat.dispatchApplyWindowInsets(view, insets)
            }
            HpTheme {
                HpSheet(
                    visible = true,
                    onDismiss = { dismissed++ },
                    canClose = guard.canClose,
                    onCloseBlocked = { guard.onCloseBlocked() },
                ) {
                    CompositionLocalProvider(LocalSheetGuard provides guard) {
                        HabitEditorContent(state = state, onEvent = { events += it }, onHistory = {})
                    }
                }
            }
        }
        rule.compose.waitForIdle()
    }

    /** Above the sheet: the middle of the scrim is behind the editor. */
    private fun tapOutside() {
        rule.compose.onNodeWithContentDescription(
            "Close",
        ).performTouchInput { click(Offset(x = centerX, y = TAP_Y_PX)) }
        rule.compose.waitForIdle()
    }

    @Test
    public fun tappingOutsideAsksInsteadOfClosingWhileSomethingIsTyped() {
        show(typed)

        tapOutside()

        assertEquals(listOf<HabitEditorEvent>(HabitEditorEvent.Close), events)
        assertEquals(0, dismissed)
    }

    @Test
    public fun tappingOutsideClosesAnUntouchedForm() {
        show(HabitEditorState(ready = true))

        tapOutside()

        assertEquals(1, dismissed)
        assertTrue(events.isEmpty())
    }

    @Test
    public fun theHeaderStaysAboveTheKeyboard() {
        show(typed)
        val before = rule.compose.onNodeWithText("Add").getBoundsInRoot().top

        rule.compose.runOnIdle { keyboard(KEYBOARD_PX) }
        rule.compose.waitForIdle()

        rule.compose.onNodeWithText("Add").assertIsDisplayed()
        rule.compose.onNodeWithText("Cancel").assertIsDisplayed()
        val after = rule.compose.onNodeWithText("Add").getBoundsInRoot().top
        assertTrue("$before -> $after", after > 0.dp && after != before)
    }

    @Test
    public fun addIsOffUntilTheFormCanBeSaved() {
        show(HabitEditorState(ready = true))

        rule.compose.onNodeWithText("Add").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Disabled))
    }

    @Test
    public fun `what ends an editor stands as far apart as in today's app`() {
        show(typed.copy(isNew = false))

        fun box(words: String) = rule.compose
            .onNode(hasText(words, substring = true) or hasContentDescription(words, substring = true))

        box("Delete habit").performScrollTo()

        val delete = box("Delete habit").getBoundsInRoot()
        val hint = box("History is kept").getBoundsInRoot()
        val history = box("View history").getBoundsInRoot()
        val more = box("More options").getBoundsInRoot()

        // 24, the line, and 16 above the first button; 12 between the hint and Delete.
        assertEquals(41f, (history.top - more.bottom).value, 1f)
        assertEquals(12f, (delete.top - hint.bottom).value, 1f)
    }

    @Test
    public fun `a Routine's Delete stands as close under the line as in today's app`() {
        rule.compose.setContent {
            HpTheme {
                HpSheet(visible = true, onDismiss = {}) {
                    CompositionLocalProvider(LocalSheetGuard provides SheetGuard()) {
                        RoutineEditorContent(state = RoutineEditorState(ready = true, isNew = false), onEvent = {})
                    }
                }
            }
        }
        rule.compose.waitForIdle()

        fun box(words: String) = rule.compose
            .onNode(hasText(words, substring = true) or hasContentDescription(words, substring = true))

        box("Delete routine").performScrollTo()

        // 24 above the line, the line, and 8 under it.
        val gap = box("Delete routine").getBoundsInRoot().top - box("More options").getBoundsInRoot().bottom
        assertEquals(33f, gap.value, 1f)
    }
}
