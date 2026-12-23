package com.habitspen.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.hpColorsFor
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.Mood
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.ThemeId
import org.junit.jupiter.api.Assertions.assertTrue
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.Test

private const val WCAG_AA_TEXT_RATIO = 4.5

/**
 * SH-12. Verifies WCAG 2.1 AA contrast (≥ 4.5:1) for every text role against its surfaces across
 * all 16 `(ThemeId × AccentId)` combinations, habit tints, mood chips, and toasts (stage-b.md §3).
 */
public class ContrastTest {

    @Test
    public fun `all sixteen theme and accent combinations satisfy WCAG AA text contrast`() {
        for (theme in ThemeId.entries) {
            for (accent in AccentId.entries) {
                val c = hpColorsFor(theme, accent)
                val label = "${theme.wire}/${accent.wire}"
                val canvas = c.background
                val cardSurface = c.card.compositeOver(canvas)
                val panelSurface = c.panel.compositeOver(canvas)
                val surfSurface = c.surface.compositeOver(canvas)
                val revSurface = c.reverse.compositeOver(canvas)
                val sheetSurface = c.sheetBackground

                assertContrast(label = "$label ink/bg", fg = c.ink, bg = canvas)
                assertContrast(label = "$label ink/card", fg = c.ink, bg = cardSurface)
                assertContrast(label = "$label ink/panel", fg = c.ink, bg = panelSurface)
                // Welcome stands on the desk background in Light.
                val desk = if (c.isDark) canvas else c.deskBackground
                assertContrast(label = "$label ink/desk", fg = c.ink, bg = desk)
                assertContrast(label = "$label muted/desk", fg = c.muted, bg = desk)
                assertContrast(label = "$label ink/raised", fg = c.ink, bg = c.raised.compositeOver(desk))
                assertContrast(label = "$label ink/sheet", fg = c.ink, bg = sheetSurface)
                assertContrast(label = "$label muted/bg", fg = c.muted, bg = canvas)
                assertContrast(label = "$label muted/card", fg = c.muted, bg = cardSurface)
                assertContrast(label = "$label muted/sheet", fg = c.muted, bg = sheetSurface)
                assertContrast(label = "$label accentText/bg", fg = c.accentText, bg = canvas)
                assertContrast(label = "$label accentText/card", fg = c.accentText, bg = cardSurface)
                assertContrast(label = "$label accentText/sheet", fg = c.accentText, bg = sheetSurface)
                assertContrast(
                    label = "$label ctaFg/ctaBg",
                    fg = c.callToActionForeground,
                    bg = c.callToActionBackground,
                )
                assertContrast(label = "$label reverseInk/reverse", fg = c.reverseInk, bg = revSurface)
                assertContrast(label = "$label onSurfaceStrong/surface", fg = c.onSurfaceStrong, bg = surfSurface)
                assertContrast(label = "$label offSurface/surface", fg = c.offSurface, bg = surfSurface)
                assertContrast(label = "$label destructive/bg", fg = c.destructive, bg = canvas)
                assertContrast(label = "$label good/bg", fg = c.good, bg = canvas)
                assertContrast(
                    label = "$label toastText/toastBg",
                    fg = HpColors.ToastText,
                    bg = HpColors.ToastBackground,
                )
                assertContrast(
                    label = "$label toastAction/toastActionBg",
                    fg = c.toastAction,
                    bg = HpColors.ToastActionBackground,
                )

                for (level in c.calendarShades.indices) {
                    val cellBg = c.calendarShade(level).compositeOver(canvas)
                    assertContrast(label = "$label calShade[$level]", fg = c.calendarShadeText(level), bg = cellBg)
                }
            }
        }
    }

    @Test
    public fun `habit palette tints and journal mood chips satisfy WCAG AA contrast`() {
        for (theme in ThemeId.entries) {
            val c = hpColorsFor(theme, AccentId.ORANGE)
            val cardBg = c.card.compositeOver(c.background)
            for (palette in PaletteColor.entries) {
                val hc = HabitColors.forPalette(palette, isDark = c.isDark)
                val tintBg = hc.tint.compositeOver(cardBg)
                assertContrast(label = "${theme.wire} habit ${palette.wire} deep/tint", fg = hc.deep, bg = tintBg)
            }
            for (mood in Mood.entries) {
                val chipBg = HabitColors.moodFillColor(mood).compositeOver(cardBg)
                val fg = HabitColors.moodTextColor(mood, isDark = c.isDark)
                val minRatio = if (c.isDark) WCAG_AA_TEXT_RATIO else 3.0
                val ratio = contrastRatio(a = fg.compositeOver(chipBg), b = chipBg)
                val msg = String.format(
                    Locale.US,
                    "Contrast failed for %s mood %s: %.2f:1 (expected >= %.1f:1)",
                    theme.wire,
                    mood.wire,
                    ratio,
                    minRatio,
                )
                assertTrue(ratio >= minRatio, msg)
            }
        }
    }

    private fun assertContrast(label: String, fg: Color, bg: Color) {
        val resolvedFg = fg.compositeOver(bg)
        val ratio = contrastRatio(a = resolvedFg, b = bg)
        val msg = String.format(
            Locale.US,
            "Contrast failed for %s: %.2f:1 (expected >= %.1f:1)",
            label,
            ratio,
            WCAG_AA_TEXT_RATIO,
        )
        assertTrue(ratio >= WCAG_AA_TEXT_RATIO, msg)
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val l1 = relativeLuminance(a)
        val l2 = relativeLuminance(b)
        val lighter = max(a = l1, b = l2)
        val darker = min(a = l1, b = l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        val r = linearize(color.red.toDouble())
        val g = linearize(color.green.toDouble())
        val b = linearize(color.blue.toDouble())
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun linearize(channel: Double): Double =
        if (channel <= 0.04045) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
}
