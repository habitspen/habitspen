package com.habitspen.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.accentColorsFor
import com.habitspen.core.designsystem.theme.hpRaised
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.ThemeId
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SH-05, SH-06, SH-08. Screenshot verification of Habits Pen typography, four themes, four
 * accents, raised drop shadows, and 2× text scaling (stage-b.md §8).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class ThemeSheetScreenshotTest {

    @get:Rule
    public val screenshotRule: ScreenshotRule = ScreenshotRule()

    @Test
    public fun themeTokensSheetAcrossAllThemesAndLargeText() {
        screenshotRule.captureMatrix(baseName = "b1_theme_tokens") {
            ThemeTokensSheet()
        }
    }

    @Test
    public fun accentsSheetInLightAndDark() {
        screenshotRule.capture(name = "b1_accents_sheet", theme = ThemeId.LIGHT) {
            AccentsSheet()
        }
    }
}

@Composable
private fun ThemeTokensSheet() {
    val colors = HpTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = HpSpace.TAB_PADDING, vertical = HpSpace.XL),
        verticalArrangement = Arrangement.spacedBy(HpSpace.L),
    ) {
        HpPageTitle(title = "Today")
        BasicText(
            text = "Outfit display 1234567890 & Urbanist body",
            style = HpType.body(sizeSp = 15f, weight = FontWeight.Medium, color = colors.muted),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.card, HpRadii.shape(HpRadii.R22))
                .border(1.dp, colors.line, HpRadii.shape(HpRadii.R22))
                .padding(HpSpace.L),
            verticalArrangement = Arrangement.spacedBy(HpSpace.S),
        ) {
            BasicText(
                text = "Card surface",
                style = HpType.display(sizeSp = 20f, weight = FontWeight.SemiBold, color = colors.ink),
            )
            BasicText(
                text = "Accessible accent text",
                style = HpType.body(sizeSp = 15f, weight = FontWeight.SemiBold, color = colors.accentText),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HpSpace.M),
        ) {
            SurfaceChipPreview(label = "Surface", raised = false, modifier = Modifier.weight(1f))
            SurfaceChipPreview(label = "Raised", raised = true, modifier = Modifier.weight(1f))
        }
        PaletteStrip(isDark = colors.isDark)
    }
}

@Composable
private fun SurfaceChipPreview(label: String, raised: Boolean, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val styled = if (raised) {
        modifier.height(48.dp).hpRaised(colors = colors, cornerRadius = HpRadii.R18)
    } else {
        modifier.height(48.dp).hpSurface(colors = colors, cornerRadius = HpRadii.R18)
    }
    Box(modifier = styled, contentAlignment = Alignment.Center) {
        BasicText(
            text = label,
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.SemiBold,
                color = if (raised) colors.ink else colors.onSurfaceStrong,
            ),
        )
    }
}

@Composable
private fun PaletteStrip(isDark: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        for (palette in PaletteColor.entries) {
            val entry = HabitColors.forPalette(palette, isDark = isDark)
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(entry.color, HpRadii.shape(HpRadii.FULL)),
            )
        }
    }
}

@Composable
private fun AccentsSheet() {
    val colors = HpTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(HpSpace.TAB_PADDING),
        verticalArrangement = Arrangement.spacedBy(HpSpace.L),
    ) {
        HpPageTitle(title = "Accents")
        for (accent in AccentId.entries) {
            val spec = accentColorsFor(accent)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.card, HpRadii.shape(HpRadii.R18))
                    .padding(HpSpace.M),
                horizontalArrangement = Arrangement.spacedBy(HpSpace.M),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(spec.lightAccent, HpRadii.shape(HpRadii.FULL)),
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(spec.darkAccent, HpRadii.shape(HpRadii.FULL)),
                )
                BasicText(
                    text = accent.wire,
                    style = HpType.body(sizeSp = 15f, weight = FontWeight.SemiBold, color = colors.ink),
                )
            }
        }
    }
}
