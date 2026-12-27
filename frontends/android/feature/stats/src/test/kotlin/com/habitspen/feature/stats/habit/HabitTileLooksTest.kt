package com.habitspen.feature.stats.habit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A habit page's number tiles set their words as tightly as today's app (`_DetailStatTile`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class HabitTileLooksTest {

    @get:Rule
    public val compose = createComposeRule()

    @Test
    public fun `two lines under a number stand as close as in today's app`() {
        val page = samplePage()
        compose.setContent {
            HpTheme {
                // So narrow that each tile's label and footnote take two lines.
                Box(Modifier.width(NARROW.dp)) { HabitTiles(header = page.header, figures = page.figures) }
            }
        }

        val tile = compose.onNodeWithContentDescription("30-day", substring = true).getUnclippedBoundsInRoot()

        // Lines of 14 at 1.25, the number's 36 with 10 above and 6 below, 16 and the edge all round.
        assertEquals(2 * 17f + 2 * 17.5f + 10f + 36f + 6f + 2 * 17.5f, (tile.bottom - tile.top).value, 2f)
    }

    private companion object {
        const val NARROW = 190
    }
}
