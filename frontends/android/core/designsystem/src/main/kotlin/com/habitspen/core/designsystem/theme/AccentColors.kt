package com.habitspen.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.habitspen.core.model.AccentId

/**
 * Verified WCAG AA accent colour bundle for one of the four [AccentId] choices across Light,
 * Dark, Black, and Liquid Glass. Mirrors Flutter `HpAccentSpec` in `hp_theme.dart`.
 */
@Immutable
public data class AccentColors(
    /** Accent identifier. */
    val id: AccentId,
    /** Decorative accent on Light (`lightAcc`). */
    val lightAccent: Color,
    /** Accessible text & CTA accent on Light (`lightAcct`, ≥ 4.5:1 on white). */
    val lightAccentText: Color,
    /** Accent on Dark, Black, and Liquid Glass (`darkAcc`). */
    val darkAccent: Color,
    /** Avatar circle background (`avatarBg`). */
    val avatarBackground: Color,
    /** Check/info icon tint on the dark `#0A0A0A` toast (`toastIcon`). */
    val toastIcon: Color,
    /** Action pill label tint on the dark `#0A0A0A` toast (`toastAction`). */
    val toastAction: Color,
    /** Three Liquid Glass backdrop glow colours: top-left, right, bottom (`glassGlows`). */
    val glassGlows: List<Color>,
    /** Higher-alpha glow colours for the small Liquid Glass theme preview (`glassPreviewGlows`). */
    val glassPreviewGlows: List<Color>,
    /** Six Light calendar heat shades, levels 0..5 (`lightCalShades`). */
    val lightCalendarShades: List<Color>,
    /** Five Dark/Black/Glass calendar heat shades, levels 1..5 (`darkCalSteps`). */
    val darkCalendarSteps: List<Color>,
) {
    /** Swatch colour shown in pickers for the given theme brightness (`swatchColor`). */
    public fun swatchColor(isDark: Boolean): Color = if (isDark) darkAccent else lightAccent
}

/** Light-mode neutral shade (`#E4E4E7`) plus the 5 orange heat shades (`HpColors.shades`). */
internal val orangeLightCalendarShades: List<Color> = listOf(
    Color(0xFFE4E4E7),
    Color(0xFFFCE6DB),
    Color(0xFFF8C5AA),
    Color(0xFFF3A379),
    Color(0xFFEE7D40),
    Color(0xFFC2410C),
)

/** All four Habits Pen accent bundles, keyed by [AccentId] (`_accentSpecs`). */
public val allAccentColors: Map<AccentId, AccentColors> = mapOf(
    AccentId.ORANGE to AccentColors(
        id = AccentId.ORANGE,
        lightAccent = Color(0xFFEA580C),
        lightAccentText = Color(0xFFC2410C),
        darkAccent = Color(0xFFFB923C),
        avatarBackground = Color(0xFFEA580C),
        toastIcon = Color(0xFFFB923C),
        toastAction = Color(0xFFFDBA74),
        glassGlows = listOf(Color(0x47EA580C), Color(0x383B82F6), Color(0x387C3AED)),
        glassPreviewGlows = listOf(Color(0xA6EA580C), Color(0x883B82F6), Color(0x787C3AED)),
        lightCalendarShades = orangeLightCalendarShades,
        darkCalendarSteps = listOf(
            Color(0xFF3A2215),
            Color(0xFF633116),
            Color(0xFF9A4315),
            Color(0xFFD96F26),
            Color(0xFFFB923C),
        ),
    ),
    AccentId.BLUE to AccentColors(
        id = AccentId.BLUE,
        lightAccent = Color(0xFF2563EB),
        lightAccentText = Color(0xFF1D4ED8),
        darkAccent = Color(0xFF60A5FA),
        avatarBackground = Color(0xFF2563EB),
        toastIcon = Color(0xFF60A5FA),
        toastAction = Color(0xFF93C5FD),
        glassGlows = listOf(Color(0x472563EB), Color(0x3806B6D4), Color(0x386366F1)),
        glassPreviewGlows = listOf(Color(0xA62563EB), Color(0x8806B6D4), Color(0x786366F1)),
        lightCalendarShades = listOf(
            Color(0xFFE4E4E7),
            Color(0xFFDBEAFE),
            Color(0xFFBFDBFE),
            Color(0xFF93C5FD),
            Color(0xFF60A5FA),
            Color(0xFF1D4ED8),
        ),
        darkCalendarSteps = listOf(
            Color(0xFF172554),
            Color(0xFF1E3A8A),
            Color(0xFF1D4ED8),
            Color(0xFF3B82F6),
            Color(0xFF60A5FA),
        ),
    ),
    AccentId.GREEN to AccentColors(
        id = AccentId.GREEN,
        lightAccent = Color(0xFF15803D),
        lightAccentText = Color(0xFF15803D),
        darkAccent = Color(0xFF4ADE80),
        avatarBackground = Color(0xFF15803D),
        toastIcon = Color(0xFF4ADE80),
        toastAction = Color(0xFF86EFAC),
        glassGlows = listOf(Color(0x4716A34A), Color(0x380D9488), Color(0x382563EB)),
        glassPreviewGlows = listOf(Color(0xA616A34A), Color(0x880D9488), Color(0x782563EB)),
        lightCalendarShades = listOf(
            Color(0xFFE4E4E7),
            Color(0xFFDCFCE7),
            Color(0xFFBBF7D0),
            Color(0xFF86EFAC),
            Color(0xFF4ADE80),
            Color(0xFF15803D),
        ),
        darkCalendarSteps = listOf(
            Color(0xFF0F2E1B),
            Color(0xFF14532D),
            Color(0xFF166534),
            Color(0xFF22C55E),
            Color(0xFF4ADE80),
        ),
    ),
    AccentId.MAGENTA to AccentColors(
        id = AccentId.MAGENTA,
        lightAccent = Color(0xFFDB2777),
        lightAccentText = Color(0xFFBE185D),
        darkAccent = Color(0xFFF472B6),
        avatarBackground = Color(0xFFBE185D),
        toastIcon = Color(0xFFF472B6),
        toastAction = Color(0xFFF9A8D4),
        glassGlows = listOf(Color(0x47DB2777), Color(0x388B5CF6), Color(0x383B82F6)),
        glassPreviewGlows = listOf(Color(0xA6DB2777), Color(0x888B5CF6), Color(0x783B82F6)),
        lightCalendarShades = listOf(
            Color(0xFFE4E4E7),
            Color(0xFFFCE7F3),
            Color(0xFFFBCFE8),
            Color(0xFFF9A8D4),
            Color(0xFFF472B6),
            Color(0xFFBE185D),
        ),
        darkCalendarSteps = listOf(
            Color(0xFF3B1124),
            Color(0xFF6B143B),
            Color(0xFF9D174D),
            Color(0xFFEC4899),
            Color(0xFFF472B6),
        ),
    ),
)

/** Returns the verified [AccentColors] bundle for [accent] (`hpAccentSpec`). */
public fun accentColorsFor(accent: AccentId): AccentColors =
    checkNotNull(allAccentColors[accent]) { "Missing AccentColors for $accent" }
