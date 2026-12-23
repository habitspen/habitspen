package com.habitspen.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * The colour [fraction] of the way from [start] to [stop], each channel on its own like Flutter's
 * `Color.lerp`. Compose's own `lerp` mixes in another colour space and comes out stronger.
 */
public fun mixColors(start: Color, stop: Color, fraction: Float): Color = Color(
    red = start.red + (stop.red - start.red) * fraction,
    green = start.green + (stop.green - start.green) * fraction,
    blue = start.blue + (stop.blue - start.blue) * fraction,
    alpha = start.alpha + (stop.alpha - start.alpha) * fraction,
)
