package com.habitspen.core.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ThemeId

private val PREVIEW_HEIGHT = 70.dp
private val PREVIEW_CORNER = 14.dp
private val BAR_HEIGHT = 20.dp
private val BAR_MARGIN = 8.dp
private val BAR_PADDING = 3.dp
private val PILL_WIDTH = 28.dp
private val PILL_HEIGHT = 12.dp
private const val GLOW_END = 0.75f

/** Where a glow of the Liquid Glass preview sits, as shares of the picture, and how far it reaches. */
private class Glow(val x: Float, val y: Float, val reach: Float)

private val glows = listOf(
    Glow(x = 0.22f, y = 0.15f, reach = 0.72f),
    Glow(x = 0.88f, y = 0.40f, reach = 0.65f),
    Glow(x = 0.35f, y = 0.90f, reach = 0.65f),
)

private class PreviewEdges(val frame: Color, val bar: Color, val pill: Color)

private fun edgesOf(theme: ThemeId): PreviewEdges = when (theme) {
    ThemeId.LIGHT -> PreviewEdges(frame = Color(0x140A0A0A), bar = Color(0x0D0A0A0A), pill = Color(0xFFFFFFFF))
    ThemeId.DARK -> PreviewEdges(frame = Color(0x14FFFFFF), bar = Color(0x0FFFFFFF), pill = Color(0xFF2E2E33))
    ThemeId.BLACK -> PreviewEdges(frame = Color(0x1AFFFFFF), bar = Color(0x26FFFFFF), pill = Color(0xFF18181B))
    ThemeId.GLASS -> PreviewEdges(frame = Color(0x24FFFFFF), bar = Color(0x2EFFFFFF), pill = Color(0x3DFFFFFF))
}

/**
 * The small picture of [theme] on the Appearance page: its ground and a little tab bar, drawn in
 * its own colours whatever theme is on (`_ThemePreviewArt`). Liquid Glass glows in [accent].
 */
@Composable
public fun HpThemePreview(theme: ThemeId, accent: AccentId, modifier: Modifier = Modifier) {
    val look = hpColorsFor(theme, accent)
    val edges = edgesOf(theme)
    val glowColors = accentColorsFor(accent).glassPreviewGlows
    val frame = RoundedCornerShape(PREVIEW_CORNER)
    val pill = RoundedCornerShape(HpRadii.FULL)
    val ground = if (theme != ThemeId.GLASS) {
        Modifier.background(look.background)
    } else {
        Modifier.background(look.background).drawWithCache {
            val brushes = glows.mapIndexed { index, glow ->
                val colour = glowColors[index % glowColors.size]
                val centre = Offset(x = size.width * glow.x, y = size.height * glow.y)
                val radius = size.width * glow.reach
                Brush.radialGradient(
                    0f to colour,
                    GLOW_END to colour.copy(alpha = 0f),
                    center = centre,
                    radius = radius,
                )
            }
            onDrawBehind { brushes.forEach { drawRect(it) } }
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(PREVIEW_HEIGHT)
            .clip(frame)
            .then(ground)
            .border(width = 1.dp, color = edges.frame, shape = frame),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(BAR_MARGIN)
                .fillMaxWidth()
                .height(BAR_HEIGHT)
                .background(color = look.surface, shape = pill)
                .border(width = 1.dp, color = edges.bar, shape = pill)
                .hpInsideEdge()
                .padding(BAR_PADDING),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(modifier = Modifier.size(width = PILL_WIDTH, height = PILL_HEIGHT).background(edges.pill, pill))
        }
    }
}
