package com.habitspen.core.designsystem.icons

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.data.iconSpecsByName
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.PaletteColor
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

private const val GRID_SIZE = 24f
private const val DEFAULT_STROKE_WIDTH = 1.8f
private const val DEFAULT_FILL_ALPHA = 0.28f
private const val MOTION_EPSILON = 0.001f
private const val RIBBON_CLIP_PAD = 2f

internal class CompiledIconPart(
    val path: Path,
    val bounds: Rect,
    val role: HpIconRole,
    val motion: HpIconMotion,
    val motionIndex: Int,
)

/**
 * Process-wide cache of parsed 24×24 [Path] instances (`stage-b.md §4`).
 */
public object HpIconCache {
    private val compiled: ConcurrentHashMap<HpIconName, List<CompiledIconPart>> = ConcurrentHashMap()

    internal fun partsFor(name: HpIconName): List<CompiledIconPart> = compiled.computeIfAbsent(name) { key ->
        val specs = iconSpecsByName[key].orEmpty()
        specs.map(::compilePart)
    }

    /** Returns the raw immutable part definitions for [name] (used by `IconShapesTest`). */
    public fun rawSpecsFor(name: HpIconName): List<HpIconPart> = iconSpecsByName[name].orEmpty()

    /** True when [name] contains any non-stroke active role part (`.f`, `.o`, `.os`, `.ko`). */
    public fun hasActiveRoleParts(name: HpIconName): Boolean = rawSpecsFor(name).any { it.role != HpIconRole.STROKE }

    private fun compilePart(spec: HpIconPart): CompiledIconPart {
        val path = when (spec) {
            is HpIconPart.Path -> PathParser().parsePathString(spec.d).toPath()

            is HpIconPart.Rect -> Path().apply {
                addRoundRect(
                    RoundRect(
                        left = spec.x,
                        top = spec.y,
                        right = spec.x + spec.width,
                        bottom = spec.y + spec.height,
                        cornerRadius = CornerRadius(x = spec.radius, y = spec.radius),
                    ),
                )
            }

            is HpIconPart.Circle -> Path().apply {
                addOval(
                    Rect(
                        left = spec.cx - spec.radius,
                        top = spec.cy - spec.radius,
                        right = spec.cx + spec.radius,
                        bottom = spec.cy + spec.radius,
                    ),
                )
            }
        }
        return CompiledIconPart(
            path = path,
            bounds = path.getBounds(),
            role = spec.role,
            motion = spec.motion,
            motionIndex = spec.motionIndex,
        )
    }
}

/**
 * Deterministic automatic habit icon matching Flutter's `hpHabitIcon` in `hp_theme.dart`
 * (stage-b.md §4 #4).
 */
public fun automaticHabitIcon(kind: HabitKind, color: ColorKey): HpIconName {
    val palette = color.palette
    if (kind == HabitKind.PERCENT) {
        return if (palette == PaletteColor.YELLOW) HpHabitIcons.SUN else HpHabitIcons.BOOK
    }
    if (kind == HabitKind.AVOID) {
        return if (palette == PaletteColor.MAGENTA || palette == PaletteColor.RED) {
            HpHabitIcons.PHONE
        } else {
            HpHabitIcons.SHIELD
        }
    }
    return checkIconForPalette(palette)
}

/**
 * Resolves a stored habit [icon] key to its drawing, falling back to [automaticHabitIcon] for
 * [IconKey.AUTOMATIC] or unknown icon names from newer app versions (stage-b.md §4 #5).
 */
public fun resolveHabitIcon(icon: IconKey, kind: HabitKind, color: ColorKey): HpIconName {
    if (icon.isHabitIcon) {
        val parsed = HpIconName.fromWire(icon.wire)
        if (parsed != null) return parsed
    }
    return automaticHabitIcon(kind = kind, color = color)
}

/**
 * Resolves a routine [icon] key (already resolved via `resolveRoutineIcon` in `:core:domain`)
 * to its drawing, falling back to [HpUiIcons.CLOCK].
 */
public fun resolveRoutineIconName(icon: IconKey): HpIconName = HpIconName.fromWire(icon.wire) ?: HpUiIcons.CLOCK

private fun checkIconForPalette(palette: PaletteColor): HpIconName = when (palette) {
    PaletteColor.ORANGE -> HpHabitIcons.RUN
    PaletteColor.AQUA -> HpHabitIcons.WATER
    PaletteColor.VIOLET -> HpHabitIcons.CALM
    PaletteColor.BLUE -> HpHabitIcons.BOOK
    PaletteColor.GREEN -> HpHabitIcons.SHIELD
    PaletteColor.MAGENTA -> HpHabitIcons.PHONE
    PaletteColor.YELLOW -> HpHabitIcons.SUN
    PaletteColor.RED -> HpHabitIcons.FLAME
    PaletteColor.GRAY -> HpHabitIcons.LEAF
}

/**
 * Draws a 24×24 role-based Habits Pen vector icon via `drawBehind` (`HpIcon` in `hp_icons.dart`,
 * stage-b.md §4 #2).
 *
 * Animated callers should pass [drawProgressProvider] or [motionStateProvider] so frame ticks
 * only redraw without recomposing (S1).
 */
@Composable
public fun HpIcon(
    icon: HpIconName,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    active: Boolean = false,
    tint: Color = HpTheme.colors.ink,
    fillColor: Color? = null,
    accent: Color = HpTheme.colors.accent,
    strokeWidth: Float = DEFAULT_STROKE_WIDTH,
    drawProgress: Float = 1f,
    drawProgressProvider: (() -> Float)? = null,
    motionState: HpIconMotionState? = null,
    motionStateProvider: (() -> HpIconMotionState?)? = null,
    contentDescription: String? = null,
) {
    val resolvedFill = fillColor ?: tint.copy(alpha = DEFAULT_FILL_ALPHA)
    val parts = HpIconCache.partsFor(icon)
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .then(semanticsModifier)
            .size(size)
            .drawBehind {
                val scaleFactor = this.size.width / GRID_SIZE
                val currentMotion = motionStateProvider?.invoke() ?: motionState
                val currentProgress = (drawProgressProvider?.invoke() ?: drawProgress)
                    .coerceIn(minimumValue = 0f, maximumValue = 1f)
                val baseStroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                scale(scaleX = scaleFactor, scaleY = scaleFactor, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                    for (part in parts) {
                        drawIconPart(
                            part = part,
                            active = active,
                            tint = tint,
                            fillColor = resolvedFill,
                            accent = accent,
                            stroke = baseStroke,
                            drawProgress = currentProgress,
                            motion = currentMotion,
                        )
                    }
                }
            },
    )
}

// Reason: draw-scope helper carries resolved colours and animation inputs without per-frame allocations.
@Suppress("LongParameterList")
private fun DrawScope.drawIconPart(
    part: CompiledIconPart,
    active: Boolean,
    tint: Color,
    fillColor: Color,
    accent: Color,
    stroke: Stroke,
    drawProgress: Float,
    motion: HpIconMotionState?,
) {
    val render: DrawScope.() -> Unit = {
        paintRole(
            part = part,
            active = active,
            tint = tint,
            fillColor = fillColor,
            accent = accent,
            stroke = stroke,
            progress = motion?.koDraw ?: drawProgress,
        )
    }
    if (motion == null || part.motion == HpIconMotion.NONE) {
        render()
        return
    }
    drawWithMotion(part = part, motion = motion, render = render)
}

private fun DrawScope.drawWithMotion(part: CompiledIconPart, motion: HpIconMotionState, render: DrawScope.() -> Unit) {
    when (part.motion) {
        HpIconMotion.NONE -> render()
        HpIconMotion.DP -> drawDpMotion(part = part, motion = motion, render = render)
        HpIconMotion.RB -> drawRbMotion(part = part, motion = motion, render = render)
        HpIconMotion.BR -> drawBrMotion(part = part, motion = motion, render = render)
        HpIconMotion.K1 -> drawKnobMotion(dx = motion.knob1Dx, render = render)
        HpIconMotion.K2 -> drawKnobMotion(dx = motion.knob2Dx, render = render)
    }
}

private fun DrawScope.drawDpMotion(part: CompiledIconPart, motion: HpIconMotionState, render: DrawScope.() -> Unit) {
    val scaleValue = motion.dpScales?.getOrNull(part.motionIndex) ?: 1f
    if (abs(scaleValue - 1f) > MOTION_EPSILON) {
        scale(scaleX = scaleValue, scaleY = scaleValue, pivot = part.bounds.center, block = render)
    } else {
        render()
    }
}

private fun DrawScope.drawRbMotion(part: CompiledIconPart, motion: HpIconMotionState, render: DrawScope.() -> Unit) {
    val clip = motion.ribbonClip
    if (clip == null || clip >= 1f - MOTION_EPSILON) {
        render()
        return
    }
    val b = part.bounds
    val clamped = clip.coerceIn(minimumValue = 0f, maximumValue = 1f)
    clipRect(
        left = b.left - RIBBON_CLIP_PAD,
        top = b.top - RIBBON_CLIP_PAD,
        right = b.right + RIBBON_CLIP_PAD,
        bottom = b.top + (b.height + RIBBON_CLIP_PAD * 2f) * clamped,
        block = render,
    )
}

private fun DrawScope.drawBrMotion(part: CompiledIconPart, motion: HpIconMotionState, render: DrawScope.() -> Unit) {
    val sy = motion.barScales?.getOrNull(part.motionIndex) ?: 1f
    if (abs(sy - 1f) <= MOTION_EPSILON) {
        render()
        return
    }
    val b = part.bounds
    withTransform(
        transformBlock = {
            translate(left = b.center.x, top = b.bottom)
            scale(scaleX = 1f, scaleY = sy, pivot = androidx.compose.ui.geometry.Offset.Zero)
            translate(left = -b.center.x, top = -b.bottom)
        },
        drawBlock = render,
    )
}

private fun DrawScope.drawKnobMotion(dx: Float, render: DrawScope.() -> Unit) {
    if (abs(dx) > MOTION_EPSILON) {
        translate(left = dx, top = 0f, block = render)
    } else {
        render()
    }
}

// Reason: draw-scope helper avoids per-frame wrapper allocation while painting role parts.
@Suppress("LongParameterList")
private fun DrawScope.paintRole(
    part: CompiledIconPart,
    active: Boolean,
    tint: Color,
    fillColor: Color,
    accent: Color,
    stroke: Stroke,
    progress: Float,
) {
    when (part.role) {
        HpIconRole.STROKE -> drawPath(path = part.path, color = tint, style = stroke)

        HpIconRole.F -> {
            if (active) drawPath(path = part.path, color = fillColor, style = Fill)
            drawPath(path = part.path, color = tint, style = stroke)
        }

        HpIconRole.F_FILL_ONLY -> {
            if (active) drawPath(path = part.path, color = fillColor, style = Fill)
        }

        HpIconRole.O -> {
            if (active) {
                drawPath(path = part.path, color = accent, style = Fill)
                drawPath(path = part.path, color = accent, style = stroke)
            } else {
                drawPath(path = part.path, color = tint, style = stroke)
            }
        }

        HpIconRole.OS -> {
            drawPath(path = part.path, color = if (active) accent else tint, style = stroke)
        }

        HpIconRole.KO -> {
            val targetPath = extractProgressPath(source = part.path, progress = progress)
            drawPath(path = targetPath, color = if (active) accent else tint, style = stroke)
        }
    }
}

private fun extractProgressPath(source: Path, progress: Float): Path {
    if (progress >= 1f - MOTION_EPSILON) return source
    if (progress <= MOTION_EPSILON) return Path()
    val measure = PathMeasure()
    measure.setPath(path = source, forceClosed = false)
    val segment = Path()
    measure.getSegment(
        startDistance = 0f,
        stopDistance = measure.length * progress,
        destination = segment,
        startWithMoveTo = true,
    )
    return segment
}
