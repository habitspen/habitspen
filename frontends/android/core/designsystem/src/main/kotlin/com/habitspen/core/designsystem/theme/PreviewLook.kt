package com.habitspen.core.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.model.ThemeId

private const val DEPTH_EDGE = 0.7f
private const val GLASS_DEPTH = 0.05f
private val CARD_RADIUS = 30.dp

private fun falling(color: Color, blur: Dp, spread: Dp, down: Dp): HpShadow =
    HpShadow(color = color, blur = blur, spread = spread, offsetX = 0.dp, offsetY = down)

private val lightCard = listOf(
    falling(color = Color(0x080A0A0A), blur = 3.dp, spread = 0.dp, down = 1.dp),
    falling(color = Color(0x0C0A0A0A), blur = 24.dp, spread = (-4).dp, down = 12.dp),
    falling(color = Color(0x0E0A0A0A), blur = 56.dp, spread = (-12).dp, down = 28.dp),
)
private val darkCard = listOf(
    falling(color = Color(0x38000000), blur = 24.dp, spread = (-4).dp, down = 12.dp),
    falling(color = Color(0x47000000), blur = 48.dp, spread = (-10).dp, down = 24.dp),
)
private val lightDepth = listOf(falling(color = Color(0x0D0A0A0A), blur = 16.dp, spread = (-4).dp, down = 8.dp))

/** Welcome's preview card (`welcome_preview.dart`): a card that stands well above the page. */
public fun Modifier.hpPreviewCard(colors: HpColors): Modifier {
    val shape = RoundedCornerShape(CARD_RADIUS)
    val shadows = when {
        colors.id == ThemeId.BLACK -> emptyList()
        colors.isDark -> darkCard
        else -> lightCard
    }
    return this
        .hpShadows(shadows, shape)
        .background(color = if (colors.isDark) colors.card else colors.panel, shape = shape)
        .border(width = 1.dp, color = if (colors.isDark) colors.hairBorder else colors.line, shape = shape)
        .hpTopHighlight(color = colors.hairTopHighlight, cornerRadius = CARD_RADIUS)
}

/** A card behind the preview card, at [strength] of its colour; the nearer one [isRaised] a little. */
public fun Modifier.hpPreviewDepth(
    colors: HpColors,
    strength: Float,
    cornerRadius: Dp,
    isRaised: Boolean = false,
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val fill = when {
        colors.isGlass -> Color.White.copy(alpha = GLASS_DEPTH * strength)
        colors.isDark -> colors.card.copy(alpha = strength)
        else -> colors.panel.copy(alpha = strength)
    }
    val edge = if (colors.isDark) colors.hairBorder else colors.line
    return this
        .hpShadows(if (isRaised && !colors.isDark) lightDepth else emptyList(), shape)
        .background(color = fill, shape = shape)
        .border(width = 1.dp, color = edge.copy(alpha = edge.alpha * strength * DEPTH_EDGE), shape = shape)
}

/** The ground of the **Perfect day** pill. */
public fun Modifier.hpPreviewPill(colors: HpColors): Modifier {
    val shadows = if (colors.id == ThemeId.BLACK) {
        emptyList()
    } else {
        listOf(
            falling(
                color = Color.Black.copy(alpha = if (colors.isDark) 0.45f else 0.10f),
                blur = 16.dp,
                spread = (-2).dp,
                down = 6.dp,
            ),
            falling(
                color = Color.Black.copy(alpha = if (colors.isDark) 0.25f else 0.05f),
                blur = 4.dp,
                spread = 0.dp,
                down = 1.dp,
            ),
        )
    }
    return this
        .hpShadows(shadows, CircleShape)
        .background(color = if (colors.isGlass) colors.sheetBackground else colors.raised, shape = CircleShape)
        .border(width = 1.dp, color = if (colors.isDark) colors.raisedBorder else colors.line, shape = CircleShape)
}

/** The soft shadow under the demonstration's finger. */
public fun Modifier.hpTouchShadow(): Modifier = hpShadows(
    shadows = listOf(falling(color = Color.Black.copy(alpha = 0.20f), blur = 11.dp, spread = 0.dp, down = 4.dp)),
    shape = CircleShape,
)
