package com.habitspen.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ThemeId

/**
 * Drop shadow specification mirroring Flutter's `BoxShadow` (`raiseShadows`, `barShadows`).
 */
@Immutable
public data class HpShadow(
    /** Shadow colour including alpha. */
    val color: Color,
    /** Blur radius (`blurRadius`). */
    val blur: Dp,
    /** Spread radius (`spreadRadius`; negative values contract the shadow). */
    val spread: Dp,
    /** Horizontal offset (`offset.dx`). */
    val offsetX: Dp,
    /** Vertical offset (`offset.dy`). */
    val offsetY: Dp,
)

/**
 * Complete 4-theme token set mirroring Flutter `HpTokens` in `frontends/mobile/lib/ui/hp_theme.dart`.
 */
@Immutable
public data class HpColors(
    /** Active theme ID (`id`). */
    val id: ThemeId,
    /** Active accent ID (`accentId`). */
    val accentId: AccentId,
    /** True for Dark, Black, and Liquid Glass (`isDark`). */
    val isDark: Boolean,
    /** True for Liquid Glass (`isGlass`). */
    val isGlass: Boolean,
    /** Primary screen canvas colour (`bg`). */
    val background: Color,
    /** Desktop / wide background colour (`deskBg`). */
    val deskBackground: Color,
    /** Secondary panel background (`panel`). */
    val panel: Color,
    /** Card and tile resting background (`card`). */
    val card: Color,
    /** Primary foreground ink (`ink`). */
    val ink: Color,
    /** Secondary muted text (`mute`). */
    val muted: Color,
    /** Soft hint placeholder text in inputs (`placeholder`). */
    val placeholder: Color,
    /** Standard hairline border (`line`). */
    val line: Color,
    /** Stronger border / focus divider (`line2`). */
    val lineStrong: Color,
    /** Decorative accent: rings, icons, full stops, active dots (`acc`). */
    val accent: Color,
    /** Accessible text accent (`acct`, ≥ 4.5:1 against canvas and card). */
    val accentText: Color,
    /** Bottom navigation bar active accent (`bacc`). */
    val barAccent: Color,
    /** Primary call-to-action button fill (`ctaBg`). */
    val callToActionBackground: Color,
    /** Primary call-to-action button foreground text (`ctaFg`). */
    val callToActionForeground: Color,
    /** User avatar background (`avatarBg`). */
    val avatarBackground: Color,
    /** Toast leading icon tint (`toastIcon`). */
    val toastIcon: Color,
    /** Toast action button text tint (`toastAction`). */
    val toastAction: Color,
    /** Three Liquid Glass backdrop radial glow colours (`glassGlows`). */
    val glassGlows: List<Color>,
    /** Perfect-day crown and celebration gold (`gold`). */
    val gold: Color,
    /** Positive trend indicator green (`good`). */
    val good: Color,
    /** Reversed pill / dark chip fill (`rev`). */
    val reverse: Color,
    /** Reversed pill / dark chip ink (`revi`). */
    val reverseInk: Color,
    /** `.surf` floating control fill (`srf`). */
    val surface: Color,
    /** Header floating surface fill (`hsrf`). */
    val headerSurface: Color,
    /** `.raised` control and segmented knob fill (`raise`). */
    val raised: Color,
    /** Strong icon/text tint on `.surf` (`on2`). */
    val onSurfaceStrong: Color,
    /** Resting icon/text tint on `.surf` (`off`). */
    val offSurface: Color,
    /** Soft neutral wash on interactive surfaces (`tint`). */
    val tint: Color,
    /** Pressed/hover fill (`hov`). */
    val hover: Color,
    /** Destructive action and error red (`del`). */
    val destructive: Color,
    /** Avoid-habit slip coral foreground (`cor`). */
    val coral: Color,
    /** Avoid-habit slip coral background (`corb`). */
    val coralBackground: Color,
    /** Switch knob colour (`sxk`). */
    val switchKnob: Color,
    /** Bottom bar active pill fill (`navFill`). */
    val navFill: Color,
    /** `.surf` 1 dp border colour (`hairBorder`). */
    val hairBorder: Color,
    /** Liquid Glass top specular edge on `.surf`, or null (`hairTopHighlight`). */
    val hairTopHighlight: Color?,
    /** `.raised` 1 dp border colour (`raiseBorder`). */
    val raisedBorder: Color,
    /** Liquid Glass top specular edge on `.raised`, or null (`raiseTopHighlight`). */
    val raisedTopHighlight: Color?,
    /** Shadows on `.raised` controls; empty on Black and Glass (`raiseShadows`). */
    val raisedShadows: List<HpShadow>,
    /** Shadows on the floating bottom bar; empty on Black (`barShadows`). */
    val barShadows: List<HpShadow>,
    /** Bottom sheet solid background (`sheetBg`). */
    val sheetBackground: Color,
    /** Modal sheet backdrop scrim (`scrim`). */
    val scrim: Color,
    /** Create menu backdrop scrim (`menuScrim`). */
    val menuScrim: Color,
    /** Navigation bar bottom wash (`navBlurWash`). */
    val navBlurWash: Color,
    /** Six calendar heat-map cell colours, levels 0..5 (`calShades`). */
    val calendarShades: List<Color>,
    /** Six calendar heat-map text colours, levels 0..5 (`calShadeTexts`). */
    val calendarShadeTexts: List<Color>,
) {
    /** Returns a copy of these theme tokens with [accent] applied (`HpTokens.forTheme`). */
    public fun withAccent(accent: AccentId): HpColors {
        if (accent == accentId) return this
        val spec = accentColorsFor(accent)
        return if (!isDark) {
            copy(
                accentId = accent,
                accent = spec.lightAccent,
                accentText = spec.lightAccentText,
                barAccent = spec.lightAccent,
                callToActionBackground = spec.lightAccentText,
                callToActionForeground = Color(0xFFFFFFFF),
                avatarBackground = spec.avatarBackground,
                toastIcon = spec.toastIcon,
                toastAction = spec.toastAction,
                glassGlows = spec.glassGlows,
                calendarShades = spec.lightCalendarShades,
            )
        } else {
            copy(
                accentId = accent,
                accent = spec.darkAccent,
                accentText = spec.darkAccent,
                barAccent = spec.darkAccent,
                callToActionBackground = spec.darkAccent,
                callToActionForeground = Color(0xFF0A0A0A),
                avatarBackground = spec.avatarBackground,
                toastIcon = spec.toastIcon,
                toastAction = spec.toastAction,
                glassGlows = spec.glassGlows,
                calendarShades = listOf(calendarShades.first()) + spec.darkCalendarSteps,
            )
        }
    }

    /** Colour for calendar heat level `0..5` (`calShade`). */
    public fun calendarShade(level: Int): Color =
        calendarShades[level.coerceIn(minimumValue = 0, maximumValue = calendarShades.lastIndex)]

    /** Text colour for calendar heat level `0..5` (`calShadeText`). */
    public fun calendarShadeText(level: Int): Color =
        calendarShadeTexts[level.coerceIn(minimumValue = 0, maximumValue = calendarShadeTexts.lastIndex)]

    /** Fixed colours shared across themes (toast, glass base, light scrim). */
    public companion object {
        /** Light itself, for a sheen that looks the same on every theme. */
        public val Sheen: Color = Color(0xFFFFFFFF)

        /** Toast container background (`#0A0A0A`). */
        public val ToastBackground: Color = Color(0xFF0A0A0A)

        /** Under what is raised, a held row or a toast: the shadow Flutter draws for a `Material`. */
        public val RaisedShadow: Color = Color(color = 0x40000000)

        /** The trend chart's daily-score line, lighter than muted words yet readable on a card. */
        public fun chartDaily(isDark: Boolean): Color =
            if (isDark) Color(color = 0xFF9E9EA8) else Color(color = 0xFF6B6B76)

        /** Toast text colour (`#FFFFFF`). */
        public val ToastText: Color = Color(0xFFFFFFFF)

        /** Toast action pill background (`#27272A`). */
        public val ToastActionBackground: Color = Color(0xFF27272A)

        /** Subtle border on the toast in dark themes (`#1AFFFFFF`). */
        public val ToastDarkBorder: Color = Color(0x1AFFFFFF)

        /** Base colour behind Liquid Glass glows (`#0B0B10`). */
        public val GlassBase: Color = Color(0xFF0B0B10)

        /** Circle behind an icon on a reversed card in the light theme (`#262626`). */
        public val OnReverse: Color = Color(0xFF262626)

        /** Standard white ink for coloured pills and solid fills. */
        public val PureWhite: Color = Color(0xFFFFFFFF)

        /** Standard near-black ink for bright pills and page dim scrims. */
        public val PureBlack: Color = Color(0xFF000000)

        /** Computes the 0..5 heat level for a percentage [value] (`HpColors.shadeLevel`). */
        public fun shadeLevel(value: Double): Int {
            val clamped = value.coerceIn(minimumValue = 0.0, maximumValue = 100.0)
            if (clamped <= 0.0) return 0
            return (clamped / 20.0).toInt().coerceIn(minimumValue = 0, maximumValue = 4) + 1
        }
    }
}
