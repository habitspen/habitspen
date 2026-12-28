package com.habitspen.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpEditorHeader
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The largest display size leaves a phone this wide. */
private const val NARROWEST_WIDTH = 320

/** [word] is on one line, whole: neither cut off nor ending in dots. */
internal fun ComposeContentTestRule.assertWhole(word: String) {
    val layouts = mutableListOf<TextLayoutResult>()
    onNodeWithText(word, useUnmergedTree = true)
        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val text = layouts.single()
    val isWhole = !text.isLineEllipsized(0) && text.getLineEnd(0, visibleEnd = true) == word.length
    assertTrue("$word is cut", isWhole && text.getLineRight(0) <= text.size.width + 1f)
}

/** The editor's header at large text, where **Cancel** shrinks and is never cut. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class EditorHeaderTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    public fun theEditorHeaderKeepsCancelWholeOnTheNarrowestPhoneAtLargeText() {
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density = density, fontScale = 2f)) {
                HpTheme {
                    Box(modifier = Modifier.width(NARROWEST_WIDTH.dp)) {
                        HpEditorHeader(title = "New habit", onCancel = {}, onSave = {}, saveLabel = "Add")
                    }
                }
            }
        }
        for (word in listOf("Cancel", "Add")) composeRule.assertWhole(word)
    }
}
