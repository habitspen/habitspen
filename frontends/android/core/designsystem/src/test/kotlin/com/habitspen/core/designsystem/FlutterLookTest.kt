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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import java.util.Locale
import kotlin.test.Test

/**
 * SH-05, SH-06. Every theme token, accent, habit colour and motion curve is what the Flutter app
 * had (stage-b.md §3). That app is gone; `flutter-answers/look.json` keeps its values. A design
 * change on purpose changes that file too.
 */
public class FlutterLookTest {

    private val look: JsonObject by lazy {
        val stream = checkNotNull(javaClass.getResourceAsStream("/flutter-answers/look.json"))
        Json.parseToJsonElement(stream.use { it.readBytes().toString(Charsets.UTF_8) }).jsonObject
    }

    private fun part(name: String): JsonObject = look.getValue(name).jsonObject

    @Test
    public fun `all four theme token sets match Flutter HpTokens exactly`() {
        val themes = mapOf(
            "light" to lightColors,
            "dark" to darkColors,
            "black" to blackColors,
            "glass" to glassColors,
        )
        assertEquals(part("themes").keys, themes.keys)
        for ((name, colors) in themes) {
            assertThemeTokens(name = name, saved = part("themes").getValue(name).jsonObject, c = colors)
        }
    }

    @Test
    public fun `all four accents match Flutter _accentSpecs exactly`() {
        assertEquals(part("accents").keys, AccentId.entries.map { it.wire }.toSet())
        for (accent in AccentId.entries) {
            val saved = part("accents").getValue(accent.wire).jsonObject
            assertAccentSpec(name = accent.wire, saved = saved, spec = accentColorsFor(accent))
        }
    }

    @Test
    public fun `all nine habit palette entries match Flutter hpPalette exactly`() {
        assertEquals(part("palette").keys, PaletteColor.entries.map { it.wire }.toSet())
        for (palette in PaletteColor.entries) {
            val entry = HabitColors.forPalette(palette, isDark = false)
            val actual = mapOf(
                "color" to entry.color,
                "light" to entry.light,
                "dark" to entry.dark,
                "tint" to entry.tint,
                "deep" to entry.deep,
            )
            assertColors(owner = palette.wire, saved = part("palette").getValue(palette.wire).jsonObject, actual)
        }
    }

    @Test
    public fun `all twelve motion curves match Flutter HpCurves exactly`() {
        val curves = mapOf(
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
        assertEquals(part("curves").keys, curves.keys)
        for ((name, easing) in curves) {
            val (a, b, c, d) = part("curves").getValue(name).jsonArray.map { it.jsonPrimitive.float }
            val saved = CubicBezierEasing(a = a, b = b, c = c, d = d)
            for (fraction in listOf(0.1f, 0.25f, 0.5f, 0.75f, 0.9f)) {
                assertEquals(
                    saved.transform(fraction),
                    easing.transform(fraction),
                    0.0001f,
                    "Curve $name differs at t=$fraction",
                )
            }
        }
    }

    private fun assertThemeTokens(name: String, saved: JsonObject, c: HpColors) {
        val roles: Map<String, Color?> = mapOf(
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
            "hairTopHighlight" to c.hairTopHighlight,
            "raiseTopHighlight" to c.raisedTopHighlight,
        )
        assertColors(owner = name, saved = saved, actual = roles)
    }

    private fun assertAccentSpec(name: String, saved: JsonObject, spec: AccentColors) {
        val lists = mapOf(
            "glassGlows" to spec.glassGlows,
            "glassPreviewGlows" to spec.glassPreviewGlows,
            "lightCalShades" to spec.lightCalendarShades,
            "darkCalSteps" to spec.darkCalendarSteps,
        )
        for ((field, colors) in lists) {
            val expected = saved.getValue(field).jsonArray.map { it.jsonPrimitive.content }
            assertEquals(expected, colors.map(::hex), "Mismatch in $name.$field")
        }
        val single = mapOf(
            "lightAcc" to spec.lightAccent,
            "lightAcct" to spec.lightAccentText,
            "darkAcc" to spec.darkAccent,
            "avatarBg" to spec.avatarBackground,
            "toastIcon" to spec.toastIcon,
            "toastAction" to spec.toastAction,
        )
        assertColors(owner = name, saved = JsonObject(saved - lists.keys), actual = single)
    }

    /** The same fields on both sides, each with the same colour, or with none. */
    private fun assertColors(owner: String, saved: JsonObject, actual: Map<String, Color?>) {
        val expected = saved.mapValues { (_, value) -> value.textOrNull() }
        assertEquals(expected, actual.mapValues { it.value?.let(::hex) }, owner)
    }

    private fun JsonElement.textOrNull(): String? = takeUnless { it is JsonNull }?.jsonPrimitive?.content

    private fun hex(color: Color): String = String.format(Locale.US, "0x%08X", color.toArgb())
}
