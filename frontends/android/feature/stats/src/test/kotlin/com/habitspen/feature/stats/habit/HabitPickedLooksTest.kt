package com.habitspen.feature.stats.habit

import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.sp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.feature.stats.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The picked day under a habit's calendar, set as today's app sets it (`_HabitPickedFooter`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class HabitPickedLooksTest {

    @get:Rule
    public val compose = createComposeRule()

    private var view: View? = null
    private var draft by mutableStateOf<String?>(null)

    private fun page() {
        compose.setContent {
            view = LocalView.current
            HpTheme {
                HabitPageContent(
                    state = samplePage(picked = SAMPLE_TODAY.minusDays(1), draft = draft),
                    onEvent = {},
                    actions = HabitPageActions(edit = {}, write = {}, editEntry = {}, openDay = {}, say = {}),
                    back = HabitBack(label = R.string.stats_back_stats, spoken = R.string.stats_back_to_stats, go = {}),
                )
            }
        }
    }

    private fun scrollTo(words: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(words))
        compose.waitForIdle()
    }

    @Test
    public fun `the day's line and the note's field have today's sizes`() {
        draft = "Two chapters"
        page()
        scrollTo("Save note")

        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Done · ", substring = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(14.sp, layouts.single().layoutInput.style.fontSize)

        // Two lines of 15 at 1.45, with 14 above and below.
        val field = compose.onNodeWithTag("note-field").fetchSemanticsNode().size.height / DENSITY
        assertEquals(2 * 15f * 1.45f + 2 * 14f, field, 1.5f)
    }

    @Test
    public fun `the note's words stand as far in as in today's app`() {
        draft = ""
        page()
        scrollTo("Save note")

        val field = compose.onNodeWithTag("note-field").fetchSemanticsNode()
        val words = compose.onNodeWithText("How did it go?", useUnmergedTree = true).fetchSemanticsNode()

        // 14 of padding and the 4 that an outlined field keeps beside its words.
        assertEquals(18f, (words.positionInRoot.x - field.positionInRoot.x) / DENSITY, 0.6f)
    }

    @Test
    public fun `the keyboard leaves the whole field in view`() {
        page()
        // "Add note" is tapped near the foot of the screen: the field appears below it and takes the focus.
        scrollTo("Add note")
        compose.runOnIdle { draft = "" }
        compose.waitForIdle()
        val keyboard = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, KEYBOARD_PX))
            .build()

        compose.runOnIdle { ViewCompat.dispatchApplyWindowInsets(checkNotNull(view), keyboard) }
        compose.waitForIdle()

        val field = compose.onNodeWithTag("note-field").fetchSemanticsNode()
        val room = compose.onRoot().fetchSemanticsNode().size.height - KEYBOARD_PX
        val below = field.positionInRoot.y + field.size.height
        assertTrue("the field ends at $below, the keyboard starts at $room", below <= room)
    }

    private companion object {
        const val DENSITY = 2f
        const val KEYBOARD_PX = 600
    }
}
