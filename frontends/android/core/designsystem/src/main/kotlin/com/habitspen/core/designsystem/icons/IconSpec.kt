package com.habitspen.core.designsystem.icons

import androidx.compose.runtime.Immutable
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.IconSet

/**
 * Visual role of a single 24×24 vector part, matching `HpIconRole` in `hp_icons.dart`.
 */
public enum class HpIconRole {
    /** Plain outline stroke (`currentColor`). */
    STROKE,

    /** Outline at rest; filled with tint/nav fill when active. */
    F,

    /** Fill-only accent body shown when active (e.g. `bed`). */
    F_FILL_ONLY,

    /** Accent shape: outline at rest; filled and stroked in accent when active. */
    O,

    /** Accent stroke when active. */
    OS,

    /** Accent stroke when active, supporting `drawProgress` path reveal. */
    KO,
}

/**
 * Part-level motion tag for bottom-bar tab icon micro-animations, matching `HpIconMotion`.
 */
public enum class HpIconMotion {
    /** Static part. */
    NONE,

    /** Four 2×2 Tiles squares scaling in sequence. */
    DP,

    /** Journal bookmark ribbon vertical clip reveal. */
    RB,

    /** Three Stats bars scaling upward from their bottom edges. */
    BR,

    /** Settings top slider knob shifting horizontally. */
    K1,

    /** Settings bottom slider knob shifting horizontally. */
    K2,
}

/**
 * Per-frame transform values for bottom-bar tab icon micro-animations (`HpIconMotionState`).
 */
@Immutable
public data class HpIconMotionState(
    /** Scale factors for the four Tiles squares (`0.48 -> 1.0`). */
    val dpScales: List<Float>? = null,
    /** Vertical clip progress for the Journal ribbon (`0 -> 1`). */
    val ribbonClip: Float? = null,
    /** Vertical scale factors for the three Stats bars (`0.55 -> 1.0`). */
    val barScales: List<Float>? = null,
    /** Horizontal translation in 24×24 units for Settings top knob (`-7 -> 0`). */
    val knob1Dx: Float = 0f,
    /** Horizontal translation in 24×24 units for Settings bottom knob (`+7 -> 0`). */
    val knob2Dx: Float = 0f,
    /** Optional override for `.ko` path reveal progress (`0 -> 1`). */
    val koDraw: Float? = null,
)

/**
 * Immutable vector geometry part on a 24×24 grid (`_PartSpec` in `hp_icons.dart`).
 */
@Immutable
public sealed interface HpIconPart {
    /** Visual role when resting or active. */
    public val role: HpIconRole

    /** Optional tab-bar motion tag. */
    public val motion: HpIconMotion

    /** Zero-based index inside a multi-part motion group (`dp`, `br`). */
    public val motionIndex: Int

    /** SVG path command string on the 24×24 grid. */
    @Immutable
    public data class Path(
        /** SVG path `d` string. */
        val d: String,
        override val role: HpIconRole = HpIconRole.STROKE,
        override val motion: HpIconMotion = HpIconMotion.NONE,
        override val motionIndex: Int = 0,
    ) : HpIconPart

    /** Rounded rectangle on the 24×24 grid. */
    @Immutable
    public data class Rect(
        /** Left coordinate. */
        val x: Float,
        /** Top coordinate. */
        val y: Float,
        /** Width. */
        val width: Float,
        /** Height. */
        val height: Float,
        /** Corner radius. */
        val radius: Float,
        override val role: HpIconRole = HpIconRole.STROKE,
        override val motion: HpIconMotion = HpIconMotion.NONE,
        override val motionIndex: Int = 0,
    ) : HpIconPart

    /** Circle on the 24×24 grid. */
    @Immutable
    public data class Circle(
        /** Center X coordinate. */
        val cx: Float,
        /** Center Y coordinate. */
        val cy: Float,
        /** Circle radius. */
        val radius: Float,
        override val role: HpIconRole = HpIconRole.STROKE,
        override val motion: HpIconMotion = HpIconMotion.NONE,
        override val motionIndex: Int = 0,
    ) : HpIconPart
}

/**
 * One selectable icon entry in the habit or routine icon picker (`shared/habit-icons.json`).
 */
@Immutable
public data class HpIconCatalogEntry(
    /** Wire icon key stored on habits and routines. */
    val key: IconKey,
    /** Vector icon drawing identifier. */
    val icon: HpIconName,
    /** Human-readable name shown on long-press and TalkBack (`shared/habit-icons.json`). */
    val displayName: String,
)

/**
 * One named set of habit icons in picker order (`shared/habit-icons.json`).
 */
@Immutable
public data class HpIconSetSpec(
    /** Matching domain [IconSet]. */
    val set: IconSet,
    /** Set heading title. */
    val name: String,
    /** Icons in this set in picker order. */
    val entries: List<HpIconCatalogEntry>,
)
