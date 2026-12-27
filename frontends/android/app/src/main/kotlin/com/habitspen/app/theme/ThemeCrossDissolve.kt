package com.habitspen.app.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ThemeId
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

/**
 * Captures the outgoing `(theme, accent)` frame on demand and fades it cleanly over the incoming
 * theme (SH-07, stage-b.md §6.1): 360 ms under Full motion, 120 ms under Reduce motion, 0 ms under
 * Remove animations.
 *
 * When idle (no theme/accent change in progress), renders [content] directly with zero off-screen
 * layer recording overhead so scrolling and tab swiping stay fast even on weak 32-bit phones.
 */
@Composable
public fun ThemeCrossDissolve(
    theme: ThemeId,
    accent: AccentId,
    modifier: Modifier = Modifier,
    onDissolveActiveChange: (Boolean) -> Unit = {},
    content: @Composable (ThemeId, AccentId) -> Unit,
) {
    val motion = HpTheme.motion
    val graphicsLayer = rememberGraphicsLayer()
    var activeKey by remember { mutableStateOf(theme to accent) }
    var capturing by remember { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf<ImageBitmap?>(null) }
    val overlayAlpha = remember { Animatable(0f) }

    LaunchedEffect(theme, accent) {
        val targetKey = theme to accent
        if (targetKey == activeKey) return@LaunchedEffect
        val fadeMs = motion.themeFadeMillis()
        if (fadeMs <= 0) {
            capturing = false
            snapshot = null
            overlayAlpha.snapTo(0f)
            activeKey = targetKey
            onDissolveActiveChange(false)
            return@LaunchedEffect
        }
        capturing = true
        withFrameNanos { }
        snapshot = captureLayerSafely(graphicsLayer)
        capturing = false
        overlayAlpha.snapTo(1f)
        onDissolveActiveChange(true)
        activeKey = targetKey
        overlayAlpha.animateTo(targetValue = 0f, animationSpec = themeFadeSpec(motion, fadeMs))
        snapshot = null
        onDissolveActiveChange(false)
    }

    val captureModifier = if (capturing) {
        Modifier.drawWithContent {
            graphicsLayer.record { this@drawWithContent.drawContent() }
            drawLayer(graphicsLayer)
        }
    } else {
        Modifier
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().then(captureModifier)) {
            content(activeKey.first, activeKey.second)
        }
        val captured = snapshot
        if (captured != null) {
            DissolveOverlay(captured = captured, alphaProvider = { overlayAlpha.value })
        }
    }
}

/** How the outgoing look leaves: slowly at both ends, as in today's app. */
internal fun themeFadeSpec(motion: HpMotion, fadeMs: Int): FiniteAnimationSpec<Float> =
    motion.fade(durationMs = fadeMs, easing = HpEasing.EaseInOutCubic)

@Composable
private fun DissolveOverlay(captured: ImageBitmap, alphaProvider: () -> Float) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = alphaProvider() }
            .drawBehind {
                drawImage(
                    image = captured,
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(width = size.width.roundToInt(), height = size.height.roundToInt()),
                )
            },
    )
}

private suspend fun captureLayerSafely(layer: androidx.compose.ui.graphics.layer.GraphicsLayer): ImageBitmap? = try {
    if (layer.size.width > 0 && layer.size.height > 0) layer.toImageBitmap() else null
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: IllegalStateException) {
    null
}
