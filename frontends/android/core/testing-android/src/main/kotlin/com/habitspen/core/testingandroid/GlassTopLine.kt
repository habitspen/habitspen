package com.habitspen.core.testingandroid

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage

/**
 * Whether a box on Liquid Glass has its light line along the top: in the column through its middle
 * the first row the box draws is lighter than the last one, which has its edge only. The box must
 * be round at a corner of the node, so that the corner shows the ground.
 */
public fun SemanticsNodeInteraction.hasGlassTopLine(): Boolean {
    val picture = captureToImage().toPixelMap()
    val ground = picture[0, 0]
    val x = picture.width / 2
    val drawn = (0 until picture.height).filter { y -> picture[x, y] != ground }
    return brightness(picture[x, drawn.first()]) - brightness(picture[x, drawn.last()]) > LINE_STEP
}

// Not one channel alone: on an orange edge red is full already.
private fun brightness(color: Color): Float = (color.red + color.green + color.blue) / CHANNELS

private const val LINE_STEP = 0.05f
private const val CHANNELS = 3
