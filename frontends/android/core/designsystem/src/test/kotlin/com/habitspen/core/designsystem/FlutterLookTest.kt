package com.habitspen.core.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.AccentColors
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.accentColorsFor
import com.habitspen.core.designsystem.theme.blackColors
import com.habitspen.core.designsystem.theme.darkColors
import com.habitspen.core.designsystem.theme.glassColors
import com.habitspen.core.designsystem.theme.lightColors
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.testing.SharedFiles
import org.junit.jupiter.api.Assertions.assertEquals
import java.util.Locale
import kotlin.test.Test

/**
 * SH-05, SH-06. Reads Flutter's `frontends/mobile/lib/ui/hp_theme.dart` directly and verifies that
 * every theme token, accent spec, habit colour, and motion curve matches Kotlin byte-for-byte
 * (stage-b.md §3).
 */
public class FlutterLookTest {

    private val dartSource: String = SharedFiles.readFlutterText("ui/hp_theme.dart")

    @Test
    public fun `all four theme token sets match Flutter HpTokens exactly`() {
        val themes = listOf(
            "light" to lightColors,
            "dark" to darkColors,
            "black" to blackColors,
            "glass" to glassColors,
        )
        for ((name, colors) in themes) {
            val block = extractParenBlock(source = dartSource, marker = "static const $name = HpTokens(")
            assertThemeTokens(name = name, block = block, c = colors)
        }
    }

    @Test
    public fun `all four accents match Flutter _accentSpecs exactly`() {
        for (accent in AccentId.entries) {
            val block = extractParenBlock(source = dartSource, marker = "HpAccentId.${accent.wire}: HpAccentSpec(")
            val actual = accentColorsFor(accent)
            assertAccentSpec(name = accent.wire, block = block, spec = actual)
        }
    }

    @Test
    public fun `all nine habit palette entries match Flutter hpPalette exactly`() {
        val paletteBlock = extractBracketBlock(source = dartSource, marker = "const hpPalette = <HpPaletteEntry>[")
        for (palette in PaletteColor.entries) {
            val entry = HabitColors.forPalette(palette, isDark = false)
            val marker = "key: '${palette.wire}',"
            val idx = paletteBlock.indexOf(marker)
            check(idx >= 0) { "Missing palette entry for ${palette.wire} in hp_theme.dart" }
            val start = paletteBlock.lastIndexOf("HpPaletteEntry(", idx)
            val block = extractParenBlockFrom(source = paletteBlock, bodyStart = start + "HpPaletteEntry(".length)
            assertColorField(owner = palette.wire, field = "color", block = block, actual = entry.color)
            assertColorField(owner = palette.wire, field = "light", block = block, actual = entry.light)
            assertColorField(owner = palette.wire, field = "dark", block = block, actual = entry.dark)
            assertColorField(owner = palette.wire, field = "tint", block = block, actual = entry.tint)
            assertColorField(owner = palette.wire, field = "deep", block = block, actual = entry.deep)
        }
    }

    @Test
    public fun `all twelve motion curves match Flutter HpCurves exactly`() {
        val curvesBlock = dartSource.substringAfter("abstract final class HpCurves {")
            .substringBefore("\n}")
        val expected = listOf(
            "easeSlide" to HpEasing.EaseSlide,
            "easeTilt" to HpEasing.EaseTilt,
            "springSoft" to HpEasing.SpringSoft,
            "spring" to HpEasing.Spring,
            "springStrong" to HpEasing.SpringStrong,
            "springTick" to HpEasing.SpringTick,
            "springKnob" to HpEasing.SpringKnob,
            "springPop" to HpEasing.SpringPop,
            "easeOut" to HpEasing.EaseOut,
            "carousel" to HpEasing.Carousel,
            "easeIn" to HpEasing.EaseIn,
            "navGlide" to HpEasing.NavGlide,
        )
        val regex = Regex("""static const (\w+) = Cubic\(([0-9.]+), ([0-9.]+), ([0-9.]+), ([0-9.]+)\)""")
        val parsed = regex.findAll(curvesBlock).associate { m ->
            val values = listOf(
                m.groupValues[2].toFloat(),
                m.groupValues[3].toFloat(),
                m.groupValues[4].toFloat(),
                m.groupValues[5].toFloat(),
            )
            m.groupValues[1] to values
        }
        assertEquals(expected.size, parsed.size, "Curve count mismatch in HpCurves")
        for ((name, easing) in expected) {
            val dartParams = checkNotNull(parsed[name]) { "Missing curve $name in hp_theme.dart" }
            val dartEasing = CubicBezierEasing(
                a = dartParams[0],
                b = dartParams[1],
                c = dartParams[2],
                d = dartParams[3],
            )
            for (fraction in listOf(0.1f, 0.25f, 0.5f, 0.75f, 0.9f)) {
                assertEquals(
                    dartEasing.transform(fraction),
                    easing.transform(fraction),
                    0.0001f,
                    "Curve $name differs at t=$fraction",
                )
            }
        }
    }

    private fun assertThemeTokens(name: String, block: String, c: HpColors) {
        val roles: List<Pair<String, Color>> = listOf(
            "bg" to c.background,
            "deskBg" to c.deskBackground,
            "panel" to c.panel,
            "card" to c.card,
            "ink" to c.ink,
            "mute" to c.muted,
            "placeholder" to c.placeholder,
            "line" to c.line,
            "line2" to c.lineStrong,
            "acc" to c.accent,
            "acct" to c.accentText,
            "bacc" to c.barAccent,
            "ctaBg" to c.callToActionBackground,
            "ctaFg" to c.callToActionForeground,
            "avatarBg" to c.avatarBackground,
            "toastIcon" to c.toastIcon,
            "toastAction" to c.toastAction,
            "gold" to c.gold,
            "good" to c.good,
            "rev" to c.reverse,
            "revi" to c.reverseInk,
            "srf" to c.surface,
            "hsrf" to c.headerSurface,
            "raise" to c.raised,
            "on2" to c.onSurfaceStrong,
            "off" to c.offSurface,
            "tint" to c.tint,
            "hov" to c.hover,
            "del" to c.destructive,
            "cor" to c.coral,
            "corb" to c.coralBackground,
            "sxk" to c.switchKnob,
            "navFill" to c.navFill,
            "hairBorder" to c.hairBorder,
            "raiseBorder" to c.raisedBorder,
            "sheetBg" to c.sheetBackground,
            "scrim" to c.scrim,
            "menuScrim" to c.menuScrim,
            "navBlurWash" to c.navBlurWash,
        )
        for ((dartField, actual) in roles) {
            assertColorField(owner = name, field = dartField, block = block, actual = actual)
        }
        assertNullableColorField(owner = name, field = "hairTopHighlight", block = block, actual = c.hairTopHighlight)
        assertNullableColorField(
            owner = name,
            field = "raiseTopHighlight",
            block = block,
            actual = c.raisedTopHighlight,
        )
    }

    private fun assertAccentSpec(name: String, block: String, spec: AccentColors) {
        assertColorField(owner = name, field = "lightAcc", block = block, actual = spec.lightAccent)
        assertColorField(owner = name, field = "lightAcct", block = block, actual = spec.lightAccentText)
        assertColorField(owner = name, field = "darkAcc", block = block, actual = spec.darkAccent)
        assertColorField(owner = name, field = "avatarBg", block = block, actual = spec.avatarBackground)
        assertColorField(owner = name, field = "toastIcon", block = block, actual = spec.toastIcon)
        assertColorField(owner = name, field = "toastAction", block = block, actual = spec.toastAction)
        assertColorListField(owner = name, field = "glassGlows", block = block, actual = spec.glassGlows)
        assertColorListField(
            owner = name,
            field = "glassPreviewGlows",
            block = block,
            actual = spec.glassPreviewGlows,
        )
        assertColorListField(owner = name, field = "darkCalSteps", block = block, actual = spec.darkCalendarSteps)
        if (name != "orange") {
            assertColorListField(
                owner = name,
                field = "lightCalShades",
                block = block,
                actual = spec.lightCalendarShades,
            )
        } else {
            val shadesBlock = extractBracketBlock(source = dartSource, marker = "static const shades = [")
            assertEquals(parseColors(shadesBlock), spec.lightCalendarShades.map { it.toArgb() }, "$name.lightCalShades")
        }
    }

    private fun assertColorField(owner: String, field: String, block: String, actual: Color) {
        val regex = Regex("""\b$field:\s*Color\(0x([0-9A-Fa-f]{8})\)""")
        val match = checkNotNull(regex.find(block)) { "Missing $field in $owner" }
        val expected = match.groupValues[1].toLong(16).toInt()
        assertEquals(
            formatHex(expected),
            formatHex(actual.toArgb()),
            "Mismatch in $owner.$field",
        )
    }

    private fun assertNullableColorField(owner: String, field: String, block: String, actual: Color?) {
        val nullRegex = Regex("""\b$field:\s*null\b""")
        if (nullRegex.containsMatchIn(block)) {
            assertEquals(null, actual, "Expected null in $owner.$field")
            return
        }
        assertColorField(
            owner = owner,
            field = field,
            block = block,
            actual = checkNotNull(actual) { "Expected non-null in $owner.$field" },
        )
    }

    private fun assertColorListField(owner: String, field: String, block: String, actual: List<Color>) {
        val listBlock = extractBracketBlock(source = block, marker = "$field: [")
        val expected = parseColors(listBlock)
        assertEquals(
            expected.map(::formatHex),
            actual.map { formatHex(it.toArgb()) },
            "Mismatch in $owner.$field",
        )
    }

    private fun parseColors(text: String): List<Int> =
        Regex("""Color\(0x([0-9A-Fa-f]{8})\)""").findAll(text).map { it.groupValues[1].toLong(16).toInt() }.toList()

    private fun extractParenBlock(source: String, marker: String): String {
        val start = source.indexOf(marker)
        check(start >= 0) { "Marker not found: $marker" }
        return extractParenBlockFrom(source = source, bodyStart = start + marker.length)
    }

    private fun extractParenBlockFrom(source: String, bodyStart: Int): String {
        var depth = 1
        var i = bodyStart
        while (i < source.length && depth > 0) {
            when (source[i]) {
                '(' -> depth++
                ')' -> depth--
            }
            i++
        }
        return source.substring(startIndex = bodyStart, endIndex = i - 1)
    }

    private fun extractBracketBlock(source: String, marker: String): String {
        val start = source.indexOf(marker)
        check(start >= 0) { "Marker not found: $marker" }
        var depth = 1
        var i = start + marker.length
        while (i < source.length && depth > 0) {
            when (source[i]) {
                '[' -> depth++
                ']' -> depth--
            }
            i++
        }
        return source.substring(startIndex = start + marker.length, endIndex = i - 1)
    }

    private fun formatHex(argb: Int): String = String.format(Locale.US, "0x%08X", argb)
}
