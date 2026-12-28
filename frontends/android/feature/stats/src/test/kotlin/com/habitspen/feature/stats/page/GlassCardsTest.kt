package com.habitspen.feature.stats.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ThemeId
import com.habitspen.core.testingandroid.hasGlassTopLine
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** STA-02. On Liquid Glass a long card and the filled number tile have the light line along their top. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class GlassCardsTest {

    @get:Rule
    public val compose = createComposeRule()

    @Test
    public fun `the first part of a long card and the filled tile have the line`() {
        compose.setContent {
            HpTheme(theme = ThemeId.GLASS) {
                val colors = HpTheme.colors
                Column(Modifier.background(HpColors.GlassBase)) {
                    val card = Modifier.testTag("card").size(width = 200.dp, height = 80.dp)
                    Box(card.cardSlice(colors, isFirst = true, isLast = true))
                    val tile = Modifier.testTag("tile").size(width = 160.dp, height = 80.dp)
                    Box(tile.statTile(colors, isReversed = true))
                }
            }
        }

        for (tag in listOf("card", "tile")) {
            assertTrue(tag, compose.onNodeWithTag(tag).hasGlassTopLine())
        }
    }
}
