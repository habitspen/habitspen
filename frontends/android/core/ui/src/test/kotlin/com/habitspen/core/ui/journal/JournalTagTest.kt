package com.habitspen.core.ui.journal

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A tag in an entry is a button, big enough for a finger. */
@RunWith(RobolectricTestRunner::class)
// Text is only measured as on a phone with real graphics.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class JournalTagTest {

    @get:Rule
    public val rule = createComposeRule()

    private val tapped = mutableListOf<String>()

    @Test
    public fun `a tag is a button of at least 48 dp that says which tag it filters by`() {
        rule.setContent {
            HpTheme {
                JournalBodyText(
                    markdown = "Up early #Sun and **out** #a",
                    style = TextStyle(),
                    modifier = Modifier.padding(48.dp),
                    onTag = { tapped += it },
                )
            }
        }

        for (tag in listOf("sun", "a")) {
            rule.onNodeWithContentDescription("Filter by tag $tag")
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
                .performSemanticsAction(SemanticsActions.OnClick)
        }
        rule.onNodeWithContentDescription("Filter by tag sun").performClick()

        assertEquals(listOf("sun", "a", "sun"), tapped)
    }
}
