package com.habitspen.core.designsystem.theme

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.habitspen.core.model.AccentId
import kotlin.math.ceil
import androidx.compose.foundation.Canvas as ComposeCanvas

private data class GlowSpec(val cx: Float, val cy: Float, val rx: Float, val ry: Float)

private data class CachedGlassBackdrop(
    val widthPx: Int,
    val heightPx: Int,
    val accent: AccentId,
    val bitmap: Bitmap,
    val imageBitmap: ImageBitmap,
)

/**
 * Caches Liquid Glass's 3-glow backdrop bitmap for one `(widthPx, heightPx, accent)` so radial
 * gradients are rendered once instead of on every frame, and drops the bitmap when no Liquid Glass
 * surface remains mounted (`_HpGlassBackdropPainter` in `hp_theme.dart`, stage-b.md §3).
 */
public object HpGlassBackdropCache {

    private val glowGeometry: List<GlowSpec> = listOf(
        // radial-gradient(60% 40% at 15% 10%, ..., transparent 70%)
        GlowSpec(cx = 0.15f, cy = 0.10f, rx = 0.60f, ry = 0.40f),
        // radial-gradient(55% 45% at 90% 35%, ..., transparent 70%)
        GlowSpec(cx = 0.90f, cy = 0.35f, rx = 0.55f, ry = 0.45f),
        // radial-gradient(60% 45% at 30% 85%, ..., transparent 70%)
        GlowSpec(cx = 0.30f, cy = 0.85f, rx = 0.60f, ry = 0.45f),
    )

    private var cached: CachedGlassBackdrop? = null
    private var activeMounts: Int = 0
    private var totalRenders: Int = 0

    /** True while a rendered Liquid Glass backdrop bitmap is held in memory. */
    public val hasCachedBitmap: Boolean
        get() = cached != null

    /** Total number of times the offscreen glow bitmap has been rendered since [resetForTest]. */
    public val renderCount: Int
        get() = totalRenders

    internal fun acquireMount() {
        activeMounts++
    }

    internal fun releaseMount() {
        activeMounts = (activeMounts - 1).coerceAtLeast(0)
        if (activeMounts == 0) {
            releaseBitmap()
        }
    }

    internal fun obtain(widthPx: Int, heightPx: Int, accent: AccentId, glowColors: List<Color>): ImageBitmap? {
        if (widthPx <= 0 || heightPx <= 0) return null
        val existing = cached
        if (existing != null &&
            existing.widthPx == widthPx &&
            existing.heightPx == heightPx &&
            existing.accent == accent
        ) {
            return existing.imageBitmap
        }
        releaseBitmap()
        val bitmap = renderBackdropBitmap(widthPx, heightPx, glowColors)
        val imageBitmap = bitmap.asImageBitmap()
        cached = CachedGlassBackdrop(
            widthPx = widthPx,
            heightPx = heightPx,
            accent = accent,
            bitmap = bitmap,
            imageBitmap = imageBitmap,
        )
        totalRenders++
        return imageBitmap
    }

    /** Releases any cached bitmap immediately (called when leaving Glass or trimming memory). */
    public fun releaseBitmap() {
        cached?.bitmap?.recycle()
        cached = null
    }

    /** Resets mount count, cache, and render counter for unit tests. */
    public fun resetForTest() {
        releaseBitmap()
        activeMounts = 0
        totalRenders = 0
    }

    // Reason: :core:designsystem intentionally omits core-ktx; explicit Bitmap.recycle() frees Glass memory on exit.
    @SuppressLint("UseKtx")
    private fun renderBackdropBitmap(widthPx: Int, heightPx: Int, glowColors: List<Color>): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val width = widthPx.toFloat()
        val height = heightPx.toFloat()

        val basePaint = Paint().apply {
            color = HpColors.GlassBase.toArgb()
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, 0f, width, height, basePaint)

        for (index in glowGeometry.indices) {
            val spec = glowGeometry[index]
            val color = glowColors[index % glowColors.size]
            val rx = width * spec.rx
            val ry = height * spec.ry
            if (rx <= 0f || ry <= 0f) continue
            canvas.save()
            canvas.translate(width * spec.cx, height * spec.cy)
            canvas.scale(1f, ry / rx)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    0f,
                    0f,
                    rx,
                    intArrayOf(color.toArgb(), color.copy(alpha = 0f).toArgb()),
                    floatArrayOf(0f, 0.70f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(0f, 0f, rx, paint)
            canvas.restore()
        }
        return bitmap
    }
}

/**
 * Paints the active theme's full-screen background: solid [HpColors.background] on Light/Dark/Black,
 * or the cached 3-glow `#0B0B10` bitmap on Liquid Glass (`HpBackdropFill` in `hp_theme.dart`).
 */
@Composable
public fun HpBackdropFill(modifier: Modifier = Modifier, colors: HpColors = HpTheme.colors) {
    if (!colors.isGlass) {
        Box(modifier = modifier.fillMaxSize().background(colors.background))
        return
    }
    DisposableEffect(Unit) {
        HpGlassBackdropCache.acquireMount()
        onDispose {
            HpGlassBackdropCache.releaseMount()
        }
    }
    ComposeCanvas(modifier = modifier.fillMaxSize()) {
        val widthPx = ceil(size.width).toInt()
        val heightPx = ceil(size.height).toInt()
        val image = HpGlassBackdropCache.obtain(
            widthPx = widthPx,
            heightPx = heightPx,
            accent = colors.accentId,
            glowColors = colors.glassGlows,
        )
        if (image != null) {
            drawImage(
                image = image,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(width = widthPx, height = heightPx),
            )
        }
    }
}

/**
 * Root backdrop container painting [HpBackdropFill] behind [content] (`HpBackdrop` in `hp_theme.dart`).
 */
@Composable
public fun HpBackdrop(
    modifier: Modifier = Modifier,
    colors: HpColors = HpTheme.colors,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        HpBackdropFill(colors = colors)
        content()
    }
}
