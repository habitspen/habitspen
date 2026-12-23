package com.habitspen.core.model

private const val HIGH_IMPORTANCE_WIRE = 3

/**
 * How a [Habit] is logged: check-off, percentage (0..100), or avoid (clean/slip).
 */
public enum class HabitKind(
    /** Wire and database identifier. */
    public val wire: String,
) {
    /** Done or not done (0 or 100). */
    CHECK("check"),

    /** Percentage value from 0 to 100. */
    PERCENT("percent"),

    /** Habit to stay away from: 100 = clean, 0 = slipped. */
    AVOID("avoid"),
    ;

    /** Wire parsing for [HabitKind]. */
    public companion object {
        /** Parses [raw] into a [HabitKind], falling back to [CHECK]. */
        public fun fromWire(raw: String?): HabitKind = entries.firstOrNull { it.wire == raw } ?: CHECK
    }
}

/**
 * How heavily a [Habit] counts in the Daily score: Low (1×), Medium (2×), or High (3×).
 */
public enum class Importance(
    /** Wire integer (`weight`: 1, 2, or 3). */
    public val wire: Int,
) {
    /** 1× weight in Daily score. */
    LOW(1),

    /** 2× weight in Daily score (default). */
    MEDIUM(2),

    /** 3× weight in Daily score. */
    HIGH(HIGH_IMPORTANCE_WIRE),
    ;

    /** Wire parsing for [Importance]. */
    public companion object {
        /** Parses [raw] into an [Importance], falling back to [MEDIUM] when null or outside 1..3. */
        public fun fromWire(raw: Int?): Importance = entries.firstOrNull { it.wire == raw } ?: MEDIUM
    }
}

/**
 * Width of a habit's Tile on Today: half width ([COMPACT]) or full width ([WIDE]).
 */
public enum class TileSize(
    /** Wire and database identifier. */
    public val wire: String,
) {
    /** Half-width tile (1 column). */
    COMPACT("compact"),

    /** Full-width tile (2 columns). */
    WIDE("wide"),
    ;

    /** Wire parsing for [TileSize]. */
    public companion object {
        /** Parses [raw] into a [TileSize]; returns [WIDE] only for exact `"wide"`, else [COMPACT]. */
        public fun fromWire(raw: String?): TileSize = if (raw == WIDE.wire) WIDE else COMPACT
    }
}

/**
 * Optional mood attached to a [JournalEntry].
 */
public enum class Mood(
    /** Wire and database identifier. */
    public val wire: String,
) {
    /** Great mood. */
    GREAT("great"),

    /** Good mood. */
    GOOD("good"),

    /** Okay mood. */
    OKAY("okay"),

    /** Low mood. */
    LOW("low"),

    /** Rough mood. */
    ROUGH("rough"),
    ;

    /** Wire parsing for [Mood]. */
    public companion object {
        /** Parses [raw] into a [Mood], or null when missing or unknown. */
        public fun fromWire(raw: String?): Mood? = entries.firstOrNull { it.wire == raw }
    }
}

/**
 * Topic grouping the 24 built-in reflection prompts (4 prompts per topic).
 */
public enum class PromptTopic(
    /** Wire identifier matching `shared/journal-prompts.json` `category`. */
    public val wire: String,
) {
    /** Gratitude prompts. */
    GRATITUDE("gratitude"),

    /** Energy prompts. */
    ENERGY("energy"),

    /** Friction prompts. */
    FRICTION("friction"),

    /** Habits prompts. */
    HABITS("habits"),

    /** Focus prompts. */
    FOCUS("focus"),

    /** Wind-down prompts. */
    WIND_DOWN("wind_down"),
    ;

    /** Wire parsing for [PromptTopic]. */
    public companion object {
        /** Parses [raw] into a [PromptTopic], or null when unknown. */
        public fun fromWire(raw: String?): PromptTopic? = entries.firstOrNull { it.wire == raw }
    }
}

/**
 * Sound played when a [Routine] reminder rings.
 */
public enum class RoutineSound(
    /** Wire and database identifier. */
    public val wire: String,
) {
    /** Sunrise tone. */
    SUNRISE("sunrise"),

    /** Chime tone (default). */
    CHIME("chime"),

    /** Soft bell tone. */
    SOFT_BELL("soft_bell"),

    /** Marimba tone. */
    MARIMBA("marimba"),

    /** No notification sound. */
    SILENT("silent"),
    ;

    /** Wire parsing for [RoutineSound]. */
    public companion object {
        /** Parses [raw] into a [RoutineSound], falling back to [CHIME]. */
        public fun fromWire(raw: String?): RoutineSound = entries.firstOrNull { it.wire == raw } ?: CHIME
    }
}

/**
 * Vibration pattern played when a [Routine] reminder rings.
 */
public enum class RoutineVibration(
    /** Wire and database identifier. */
    public val wire: String,
) {
    /** No vibration. */
    NONE("none"),

    /** Heartbeat vibration pattern. */
    HEARTBEAT("heartbeat"),

    /** Pulse vibration pattern (default). */
    PULSE("pulse"),

    /** Long-wave vibration pattern. */
    LONG_WAVE("long_wave"),

    /** Rapid vibration pattern. */
    RAPID("rapid"),
    ;

    /** Wire parsing for [RoutineVibration]. */
    public companion object {
        /** Parses [raw] into a [RoutineVibration], falling back to [PULSE]. */
        public fun fromWire(raw: String?): RoutineVibration = entries.firstOrNull { it.wire == raw } ?: PULSE
    }
}

/**
 * The four Habits Pen themes, stored per device in `meta.theme` (04 §3.1).
 */
public enum class ThemeId(
    /** Wire value stored in `meta.theme`. */
    public val wire: String,
    /** True for Dark, Black, and Liquid Glass themes. */
    public val isDark: Boolean,
) {
    /** Light (*Grey mist*, default). */
    LIGHT(wire = "light", isDark = false),

    /** Dark (*Graphite*). */
    DARK(wire = "dark", isDark = true),

    /** True black for OLED. */
    BLACK(wire = "black", isDark = true),

    /** Frosted Liquid Glass. */
    GLASS(wire = "glass", isDark = true),
    ;

    /** Wire parsing for [ThemeId]. */
    public companion object {
        /** Parses [raw] into a [ThemeId], falling back to [LIGHT] when absent or unknown. */
        public fun fromWire(raw: String?): ThemeId = entries.firstOrNull { it.wire == raw } ?: LIGHT
    }
}

/**
 * The four per-device accent colours, stored in `meta.hp_accent` (04 §3.1).
 */
public enum class AccentId(
    /** Wire value stored in `meta.hp_accent`. */
    public val wire: String,
) {
    /** Orange (default). */
    ORANGE("orange"),

    /** Blue. */
    BLUE("blue"),

    /** Green. */
    GREEN("green"),

    /** Magenta. */
    MAGENTA("magenta"),
    ;

    /** Wire parsing for [AccentId]. */
    public companion object {
        /** Parses [raw] into an [AccentId], falling back to [ORANGE] when absent or unknown. */
        public fun fromWire(raw: String?): AccentId = entries.firstOrNull { it.wire == raw } ?: ORANGE
    }
}
