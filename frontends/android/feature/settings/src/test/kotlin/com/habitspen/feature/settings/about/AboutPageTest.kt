package com.habitspen.feature.settings.about

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class AboutPageTest {

    @get:Rule
    public val compose = createComposeRule()

    @Test
    public fun `the name under the mark is two words`() {
        compose.setContent {
            HpTheme { AboutContent(version = "5.0.0", onBack = {}, onLicences = {}, onLink = {}) }
        }

        compose.onNodeWithText("Habits Pen").assertExists()
    }

    @Test
    @Config(fontScale = 2f)
    public fun `the words reach to 8 before the row's arrow`() {
        compose.setContent {
            HpTheme { AboutContent(version = "5.0.0", onBack = {}, onLicences = {}, onLink = {}) }
        }
        fun width(start: String): Float {
            val node = compose.onNodeWithText(start, substring = true, useUnmergedTree = true)
            val words = node.getUnclippedBoundsInRoot()
            return (words.right - words.left).value
        }

        // Both wrap, so each takes all its room. Only the privacy row ends in an arrow of 18, 8 further on.
        val arrowTakes = width("Habits Pen for Android") - width("What Habits Pen keeps")
        assertEquals(26f, arrowTakes, 0.5f)
    }
}
