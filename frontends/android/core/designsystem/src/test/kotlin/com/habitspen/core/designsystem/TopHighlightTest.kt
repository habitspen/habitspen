package com.habitspen.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSegmented
import com.habitspen.core.designsystem.controls.hpBadge
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.model.ThemeId
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ST-03. Liquid Glass's light line along a box's top is 1 dp, as today's app's, not one pixel. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class TopHighlightTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    public fun `the line along the top is 1 dp high`() {
        composeRule.setContent {
            Box(
                Modifier
                    .testTag("box")
                    .size(width = 200.dp, height = 100.dp)
                    .background(Color.Black)
                    .hpTopHighlight(color = Color.White, cornerRadius = 20.dp),
            )
        }

        val picture = composeRule.onNodeWithTag("box").captureToImage().toPixelMap()
        val middle = picture.width / 2

        // Two pixels on a phone with two to a dp, and nothing under them.
        assertTrue("first row ${picture[middle, 0]}", picture[middle, 0].red > 0.9f)
        assertTrue("second row ${picture[middle, 1]}", picture[middle, 1].red > 0.9f)
        assertTrue("third row ${picture[middle, 2]}", picture[middle, 2].red < 0.1f)
    }

    @Test
    public fun `on Liquid Glass the switch's track and the resize badge have it`() {
        composeRule.setContent {
            HpTheme(theme = ThemeId.GLASS) {
                Column(Modifier.background(Color.Black)) {
                    HpSegmented(
                        options = listOf("Habits", "Routines", "Groups"),
                        selectedIndex = 0,
                        onSelect = {},
                        modifier = Modifier.testTag("track"),
                    )
                    Box(Modifier.testTag("badge").size(32.dp).hpBadge(HpTheme.colors))
                }
            }
        }

        for (tag in listOf("track", "badge")) {
            val box = composeRule.onNodeWithTag(tag).captureToImage().toPixelMap()
            val x = box.width / 2
            val drawn = (0 until box.height).filter { y -> box[x, y] != box[0, 0] }
            val step = box[x, drawn.first()].red - box[x, drawn.last()].red
            assertTrue("$tag: the top is $step lighter than the bottom", step > 0.05f)
        }
    }
}
