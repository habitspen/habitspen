package com.habitspen.feature.settings.guest

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class GuestPagesTest {

    @get:Rule
    public val compose = createComposeRule()

    @Test
    public fun `what a guest is told is set as small as in today's app`() {
        compose.setContent { HpTheme { GuestAccountPage(onBack = {}, onAccount = {}) } }

        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("You are using Habits Pen without an account", substring = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }

        assertEquals(14f, layouts.single().layoutInput.style.fontSize.value)
    }

    @Test
    public fun `the cloud card follows what a guest is told as closely as in today's app`() {
        compose.setContent { HpTheme { GuestAccountPage(onBack = {}, onAccount = {}) } }

        val told = compose.onNodeWithText("You are using Habits Pen without an account", substring = true)
            .getUnclippedBoundsInRoot()
        val title = compose.onNodeWithText("Cloud sync", useUnmergedTree = true).getUnclippedBoundsInRoot()

        // 12 to the card, its edge and 16 to its first line.
        assertEquals(29f, (title.top - told.bottom).value, 1f)
    }
}
