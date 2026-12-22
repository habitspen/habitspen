package com.habitspen.core.model

/**
 * The 9 Habits Pen palette colours drawn on screen and used by [Journal]s.
 */
public enum class PaletteColor(
    /** Wire and database identifier matching `backend/app/schemas.py` `JOURNAL_COLORS`. */
    public val wire: String,
) {
    /** Blue palette colour. */
    BLUE("blue"),

    /** Orange palette colour. */
    ORANGE("orange"),

    /** Aqua palette colour. */
    AQUA("aqua"),

    /** Yellow palette colour. */
    YELLOW("yellow"),

    /** Magenta palette colour. */
    MAGENTA("magenta"),

    /** Green palette colour. */
    GREEN("green"),

    /** Violet palette colour. */
    VIOLET("violet"),

    /** Red palette colour. */
    RED("red"),

    /** Gray palette colour (renders as accent for routines). */
    GRAY("gray"),
    ;

    /** Wire parsing for [PaletteColor]. */
    public companion object {
        /**
         * Parses [raw] (trimmed and case-folded) into a [PaletteColor], falling back to [ORANGE].
         */
        public fun fromWire(raw: String?): PaletteColor {
            if (raw == null) return ORANGE
            val folded = raw.trimWhiteSpace().foldCase()
            return entries.firstOrNull { it.wire == folded } ?: ORANGE
        }
    }
}

/**
 * The 24 wire colour names accepted by the server (`schemas.py` `COLORS`, same order),
 * each mapping to one of the 9 drawn [PaletteColor]s.
 */
public enum class ColorKey(
    /** Wire and database identifier. */
    public val wire: String,
    /** Drawn Habits Pen palette colour (maps the 15 legacy aliases per Flutter `_legacyColorMap`). */
    public val palette: PaletteColor,
) {
    /** Blue wire key. */
    BLUE("blue", PaletteColor.BLUE),

    /** Orange wire key. */
    ORANGE("orange", PaletteColor.ORANGE),

    /** Aqua wire key. */
    AQUA("aqua", PaletteColor.AQUA),

    /** Yellow wire key. */
    YELLOW("yellow", PaletteColor.YELLOW),

    /** Magenta wire key. */
    MAGENTA("magenta", PaletteColor.MAGENTA),

    /** Green wire key. */
    GREEN("green", PaletteColor.GREEN),

    /** Violet wire key. */
    VIOLET("violet", PaletteColor.VIOLET),

    /** Red wire key. */
    RED("red", PaletteColor.RED),

    /** Gray wire key. */
    GRAY("gray", PaletteColor.GRAY),

    /** Legacy sky alias (maps to [PaletteColor.AQUA]). */
    SKY("sky", PaletteColor.AQUA),

    /** Legacy teal alias (maps to [PaletteColor.AQUA]). */
    TEAL("teal", PaletteColor.AQUA),

    /** Legacy cyan alias (maps to [PaletteColor.AQUA]). */
    CYAN("cyan", PaletteColor.AQUA),

    /** Legacy purple alias (maps to [PaletteColor.VIOLET]). */
    PURPLE("purple", PaletteColor.VIOLET),

    /** Legacy indigo alias (maps to [PaletteColor.VIOLET]). */
    INDIGO("indigo", PaletteColor.VIOLET),

    /** Legacy pink alias (maps to [PaletteColor.MAGENTA]). */
    PINK("pink", PaletteColor.MAGENTA),

    /** Legacy rose alias (maps to [PaletteColor.RED]). */
    ROSE("rose", PaletteColor.RED),

    /** Legacy amber alias (maps to [PaletteColor.YELLOW]). */
    AMBER("amber", PaletteColor.YELLOW),

    /** Legacy gold alias (maps to [PaletteColor.YELLOW]). */
    GOLD("gold", PaletteColor.YELLOW),

    /** Legacy emerald alias (maps to [PaletteColor.GREEN]). */
    EMERALD("emerald", PaletteColor.GREEN),

    /** Legacy lime alias (maps to [PaletteColor.GREEN]). */
    LIME("lime", PaletteColor.GREEN),

    /** Legacy grey alias (maps to [PaletteColor.GRAY]). */
    GREY("grey", PaletteColor.GRAY),

    /** Legacy slate alias (maps to [PaletteColor.GRAY]). */
    SLATE("slate", PaletteColor.GRAY),

    /** Legacy zinc alias (maps to [PaletteColor.GRAY]). */
    ZINC("zinc", PaletteColor.GRAY),

    /** Legacy neutral alias (maps to [PaletteColor.GRAY]). */
    NEUTRAL("neutral", PaletteColor.GRAY),
    ;

    /** Wire parsing for [ColorKey]. */
    public companion object {
        /**
         * Parses [raw] (case-insensitively) into a [ColorKey], falling back to [fallback]
         * (`BLUE` for habits, `GRAY` for routines).
         */
        public fun fromWire(raw: String?, fallback: ColorKey = BLUE): ColorKey {
            if (raw.isNullOrEmpty()) return fallback
            val folded = raw.foldCase()
            return entries.firstOrNull { it.wire == folded } ?: fallback
        }
    }
}
