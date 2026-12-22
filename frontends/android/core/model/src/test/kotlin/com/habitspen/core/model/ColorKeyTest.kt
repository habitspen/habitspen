package com.habitspen.core.model

import com.habitspen.core.testing.SharedFiles
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test

/**
 * Verifies [ColorKey] and [PaletteColor] match `backend/app/schemas.py` verbatim (03 §8).
 */
public class ColorKeyTest {

    @Test
    public fun `ColorKey matches server COLORS in exact order`() {
        val serverColors = parsePythonTuple("COLORS")
        assertEquals(24, serverColors.size)
        assertEquals(serverColors, ColorKey.entries.map { it.wire })
    }

    @Test
    public fun `PaletteColor matches server JOURNAL_COLORS in exact order`() {
        val journalColors = parsePythonTuple("JOURNAL_COLORS")
        assertEquals(9, journalColors.size)
        assertEquals(journalColors, PaletteColor.entries.map { it.wire })
    }

    @Test
    public fun `legacy color keys map to Flutter palette colors`() {
        val expected = mapOf(
            ColorKey.SKY to PaletteColor.AQUA,
            ColorKey.TEAL to PaletteColor.AQUA,
            ColorKey.CYAN to PaletteColor.AQUA,
            ColorKey.PURPLE to PaletteColor.VIOLET,
            ColorKey.INDIGO to PaletteColor.VIOLET,
            ColorKey.PINK to PaletteColor.MAGENTA,
            ColorKey.ROSE to PaletteColor.RED,
            ColorKey.AMBER to PaletteColor.YELLOW,
            ColorKey.GOLD to PaletteColor.YELLOW,
            ColorKey.EMERALD to PaletteColor.GREEN,
            ColorKey.LIME to PaletteColor.GREEN,
            ColorKey.GREY to PaletteColor.GRAY,
            ColorKey.SLATE to PaletteColor.GRAY,
            ColorKey.ZINC to PaletteColor.GRAY,
            ColorKey.NEUTRAL to PaletteColor.GRAY,
        )
        for ((key, palette) in expected) {
            assertEquals(palette, key.palette, "Legacy mapping for $key")
        }
        for (direct in ColorKey.entries.take(9)) {
            assertEquals(direct.wire, direct.palette.wire)
        }
    }

    @Test
    public fun `ColorKey and PaletteColor fromWire handle case, whitespace, and fallbacks`() {
        assertEquals(ColorKey.VIOLET, ColorKey.fromWire("VIOLET"))
        assertEquals(ColorKey.AQUA, ColorKey.fromWire("Aqua"))
        assertEquals(ColorKey.BLUE, ColorKey.fromWire(null))
        assertEquals(ColorKey.BLUE, ColorKey.fromWire(""))
        assertEquals(ColorKey.BLUE, ColorKey.fromWire("chartreuse"))
        assertEquals(ColorKey.GRAY, ColorKey.fromWire("unknown", fallback = ColorKey.GRAY))

        assertEquals(PaletteColor.GREEN, PaletteColor.fromWire("  GrEeN \u00A0"))
        assertEquals(PaletteColor.ORANGE, PaletteColor.fromWire(null))
        assertEquals(PaletteColor.ORANGE, PaletteColor.fromWire("teal"))
    }

    private fun parsePythonTuple(constantName: String): List<String> {
        val schemas = SharedFiles.readBackendText("schemas.py")
        val regex = Regex(
            """^$constantName\s*=\s*\((.*?)\)""",
            setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL),
        )
        val match = checkNotNull(regex.find(schemas)) { "Could not locate $constantName in schemas.py" }
        val body = match.groupValues[1]
            .lines()
            .joinToString("\n") { line -> line.substringBefore('#') }
        return Regex(""""([^"]+)"""").findAll(body).map { it.groupValues[1] }.toList()
    }
}
