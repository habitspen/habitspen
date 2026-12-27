package com.habitspen.core.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What today's app's text takes from its toolkit where its own style names nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class InheritedTypeTest {

    @get:Rule
    public val compose = createComposeRule()

    private fun styles(build: @Composable () -> List<TextStyle>): List<TextStyle> {
        var made = emptyList<TextStyle>()
        compose.setContent { made = build() }
        compose.waitForIdle()
        return made
    }

    @Test
    public fun `a text without a line height of its own has the toolkit's`() {
        val made = styles { listOf(HpType.body(), HpType.display(sizeSp = 20f), HpType.caption()) }

        made.forEach { assertEquals(1.43f.em, it.lineHeight) }
    }

    @Test
    public fun `a painted or replaced style keeps the font's own line`() {
        val made = styles { listOf(HpType.body(lineHeightMultiple = null)) }

        assertEquals(TextUnit.Unspecified, made.single().lineHeight)
    }

    @Test
    public fun `letters are measured unrounded, as today's app measures them`() {
        val made = styles { listOf(HpType.body(), HpType.display(sizeSp = 20f)) }

        made.forEach { assertEquals(TextMotion.Animated, it.textMotion) }
    }

    @Test
    public fun `letters stand as far apart with large text as with normal text`() {
        var spacing = 0f
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 2f)) {
                val style = HpType.body()
                spacing = with(LocalDensity.current) { style.letterSpacing.toPx() }
            }
        }
        compose.waitForIdle()

        // A quarter of a dp, as at normal text: half a pixel here.
        assertEquals(0.5f, spacing, 0.01f)
    }
}
