package com.habitspen.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/**
 * Shows [content] at its own size, or smaller where that doesn't fit (Flutter's
 * `FittedBox(fit: BoxFit.scaleDown)`). It never grows and never wraps a text.
 */
@Composable
public fun ScaleDown(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        val width = placeables.maxOfOrNull { it.width } ?: 0
        val height = placeables.maxOfOrNull { it.height } ?: 0
        val byWidth = if (width > constraints.maxWidth) constraints.maxWidth.toFloat() / width else 1f
        val byHeight = if (height > constraints.maxHeight) constraints.maxHeight.toFloat() / height else 1f
        val scale = minOf(a = byWidth, b = byHeight)
        val outer = constraints.copy(minWidth = 0, minHeight = 0)
        layout(
            width = (width * scale).roundToInt().coerceIn(minimumValue = outer.minWidth, maximumValue = outer.maxWidth),
            height = (height * scale).roundToInt().coerceIn(
                minimumValue = outer.minHeight,
                maximumValue = outer.maxHeight,
            ),
        ) {
            for (placeable in placeables) {
                if (scale >= 1f) {
                    placeable.place(x = 0, y = 0)
                } else {
                    placeable.placeWithLayer(x = 0, y = 0) {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(pivotFractionX = 0f, pivotFractionY = 0f)
                    }
                }
            }
        }
    }
}
