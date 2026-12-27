package com.habitspen.feature.stats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.feature.stats.completion.CompletionHead
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Today's app gives a habit's name and its share equal halves of the line and starts the share
 * where its half starts, not at the line's end (`_HabitCompletionRow` in `stats_screen.dart`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class CompletionHeadTest {

    @get:Rule
    public val compose = createComposeRule()

    @Test
    public fun `the share starts in the middle of the line`() {
        val row = sampleRows().first().copy(name = "Run", percent = 57, isPercent = false)
        compose.setContent {
            HpTheme {
                Box(Modifier.width(LINE.dp)) { CompletionHead(row) }
            }
        }

        // The dot and two gaps of 10, then half of what is left.
        val left = compose.onNodeWithText("57%").getUnclippedBoundsInRoot().left.value
        assertEquals((LINE - 30f) / 2 + 30f, left, 0.6f)
    }

    private companion object {
        const val LINE = 300
    }
}
