package com.habitspen.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * Fixed notebook artwork colours used by `HpBrandMark` (`hp_icons.dart`).
 * Lives in `theme` so all colour literals remain owned by the theme package (HP02).
 */
public object HpBrandColors {
    /** Soft shadow page behind the notebook (`#38000000`). */
    public val ShadowSheet: Color = Color(0x38000000)

    /** Translucent back page (`#99FFFFFF`). */
    public val BackPage: Color = Color(0x99FFFFFF)

    /** Subtle front page edge line (`#1F000000`). */
    public val PageEdgeLine: Color = Color(0x1F000000)

    /** Notebook dark cover (`#0A0A0A`). */
    public val Cover: Color = Color(0xFF0A0A0A)

    /** Notebook dark grey spine (`#262626`). */
    public val Spine: Color = Color(0xFF262626)

    /** Spiral binding rings (`#404040`). */
    public val Ring: Color = Color(0xFF404040)

    /** Fixed Light surface tile colour for cold-start launch intro (`#F4F4F7`). */
    public val LaunchTile: Color = Color(0xFFF4F4F7)

    /** Fixed Orange ribbon accent for cold-start launch intro (`#EA580C`). */
    public val LaunchAccent: Color = Color(0xFFEA580C)
}
