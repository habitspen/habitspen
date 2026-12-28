package com.habitspen.core.designsystem.icons

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.theme.HpBrandColors
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpFonts
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType

private const val BRAND_GRID = 160f
private const val EYE_GRID = 24f
private const val EYE_DURATION_MS = 220

private val eyeOutlinePath: Path =
    PathParser().parsePathString("M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z").toPath()

private val brandRibbonPath: Path = Path().apply {
    moveTo(x = 102f, y = 24f)
    lineTo(x = 114f, y = 24f)
    lineTo(x = 114f, y = 46f)
    lineTo(x = 108f, y = 41f)
    lineTo(x = 102f, y = 46f)
    close()
}

private val brandCheckPath: Path = Path().apply {
    moveTo(x = 71.8f, y = 82.9f)
    lineTo(x = 85.8f, y = 97.0f)
    lineTo(x = 112.2f, y = 67.0f)
}

private val ringCentersY: FloatArray = floatArrayOf(44f, 68f, 92f, 116f)

/**
 * The Habits Pen spiral notebook mark (`HpBrandMark` in `hp_icons.dart`).
 */
@Composable
public fun HpBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 60.dp,
    tileColor: Color? = null,
    accentColor: Color? = null,
) {
    val colors = HpTheme.colors
    val resolvedTile = tileColor ?: if (colors.isDark) colors.raised else HpBrandColors.LaunchTile
    val resolvedAccent = accentColor ?: colors.accent
    val cd = stringResource(R.string.ds_brand_logo_cd)
    Box(
        modifier = modifier
            .semantics {
                contentDescription = cd
                role = Role.Image
            }
            .size(size)
            .drawBehind {
                drawBrandMark(tileColor = resolvedTile, accentColor = resolvedAccent)
            },
    )
}

private fun DrawScope.drawBrandMark(tileColor: Color, accentColor: Color) {
    val factor = size.width / BRAND_GRID
    scale(scaleX = factor, scaleY = factor, pivot = Offset.Zero) {
        drawRoundRect(
            color = tileColor,
            topLeft = Offset.Zero,
            size = Size(width = BRAND_GRID, height = BRAND_GRID),
            cornerRadius = CornerRadius(x = 36f, y = 36f),
        )
        withTransform(
            transformBlock = {
                translate(left = 76f, top = 80f)
                scale(scaleX = 0.92f, scaleY = 0.92f, pivot = Offset.Zero)
                rotate(degrees = -6f, pivot = Offset.Zero)
                translate(left = -85.5f, top = -83f)
            },
        ) {
            drawNotebookLayers(accentColor = accentColor)
        }
    }
}

private fun DrawScope.drawNotebookLayers(accentColor: Color) {
    drawRoundRect(
        color = HpBrandColors.ShadowSheet,
        topLeft = Offset(x = 44f, y = 32f),
        size = Size(width = 100f, height = 110f),
        cornerRadius = CornerRadius(x = 16f, y = 16f),
    )
    drawRoundRect(
        color = HpBrandColors.BackPage,
        topLeft = Offset(x = 48f, y = 30f),
        size = Size(width = 94f, height = 108f),
        cornerRadius = CornerRadius(x = 14f, y = 14f),
    )
    drawRoundRect(
        color = HpColors.PureWhite,
        topLeft = Offset(x = 44f, y = 27f),
        size = Size(width = 94f, height = 109f),
        cornerRadius = CornerRadius(x = 15f, y = 15f),
    )
    drawLine(
        color = HpBrandColors.PageEdgeLine,
        start = Offset(x = 131f, y = 40f),
        end = Offset(x = 131f, y = 124f),
        strokeWidth = 1.5f,
    )
    drawRoundRect(
        color = HpBrandColors.Cover,
        topLeft = Offset(x = 38f, y = 24f),
        size = Size(width = 90f, height = 112f),
        cornerRadius = CornerRadius(x = 16f, y = 16f),
    )
    val spinePath = Path().apply {
        addRoundRect(
            RoundRect(
                left = 38f,
                top = 24f,
                right = 60f,
                bottom = 136f,
                topLeftCornerRadius = CornerRadius(x = 16f, y = 16f),
                bottomLeftCornerRadius = CornerRadius(x = 16f, y = 16f),
            ),
        )
    }
    drawPath(path = spinePath, color = HpBrandColors.Spine)
    drawPath(path = brandRibbonPath, color = accentColor)
    for (cy in ringCentersY) {
        drawCircle(color = HpBrandColors.Cover, radius = 4.5f, center = Offset(x = 45f, y = cy))
        drawRoundRect(
            color = HpBrandColors.Ring,
            topLeft = Offset(x = 27f, y = cy - 4.5f),
            size = Size(width = 18f, height = 9f),
            cornerRadius = CornerRadius(x = 4.5f, y = 4.5f),
        )
    }
    drawPath(
        path = brandCheckPath,
        color = HpColors.PureWhite,
        style = Stroke(width = 12f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

/**
 * "Habits Pen" notebook mark + Outfit wordmark (`HpBrandLockup` in `hp_icons.dart`).
 */
@Composable
public fun HpBrandLockup(
    modifier: Modifier = Modifier,
    markSize: Dp = 54.dp,
    fontSizeSp: Float = 23f,
    gap: Dp = 10.dp,
) {
    val colors = HpTheme.colors
    val firstWord = stringResource(R.string.ds_brand_wordmark_first)
    val secondWord = stringResource(R.string.ds_brand_wordmark_second)
    val wordmark = buildAnnotatedString {
        append(firstWord)
        withStyle(
            SpanStyle(
                fontFamily = HpFonts.Outfit,
                fontSize = HpType.sp(fontSizeSp),
                fontWeight = FontWeight.Light,
                color = colors.accentText,
            ),
        ) {
            append(secondWord)
        }
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        HpBrandMark(size = markSize)
        BasicText(
            text = wordmark,
            style = TextStyle(
                fontFamily = HpFonts.Outfit,
                fontSize = HpType.sp(fontSizeSp),
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.4f).sp,
                color = colors.ink,
            ),
        )
    }
}

/**
 * Animated password eye icon that draws a diagonal slash across when [obscured] (`HpEyeIcon`).
 */
@Composable
public fun HpEyeIcon(
    obscured: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    color: Color = HpTheme.colors.ink,
    backgroundColor: Color? = null,
) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val resolvedBg = backgroundColor ?: if (colors.isDark) colors.card else HpColors.PureWhite
    val slash by animateFloatAsState(
        targetValue = if (obscured) 1f else 0f,
        animationSpec = motion.motionTween(durationMs = EYE_DURATION_MS),
        label = "HpEyeSlash",
    )
    Box(
        modifier = modifier
            .size(size)
            .drawBehind {
                val factor = this.size.width / EYE_GRID
                scale(scaleX = factor, scaleY = factor, pivot = Offset.Zero) {
                    val stroke = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawPath(path = eyeOutlinePath, color = color, style = stroke)
                    val pupilScale = (1f - 0.35f * slash).coerceIn(minimumValue = 0.5f, maximumValue = 1f)
                    drawCircle(
                        color = color.copy(alpha = (1f - 0.35f * slash).coerceIn(minimumValue = 0f, maximumValue = 1f)),
                        radius = 3f * pupilScale,
                        center = Offset(x = 12f, y = 12f),
                        style = stroke,
                    )
                    if (slash > 0.01f) {
                        val end = Offset(x = 3f + 18f * slash, y = 3f + 18f * slash)
                        drawLine(
                            color = resolvedBg,
                            start = Offset(x = 3f, y = 3f),
                            end = end,
                            strokeWidth = 4.2f,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = color,
                            start = Offset(x = 3f, y = 3f),
                            end = end,
                            strokeWidth = 2f,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            },
    )
}

/**
 * Small gold crown sitting above exact 100% week days (`HpCrownIcon` in `hp_icons.dart`).
 */
@Composable
public fun HpCrownIcon(modifier: Modifier = Modifier, size: Dp = 14.dp, color: Color = HpTheme.colors.gold) {
    Box(
        modifier = modifier
            .size(width = size, height = size * 0.78f)
            .drawBehind {
                val w = this.size.width
                val h = this.size.height
                val crown = Path().apply {
                    moveTo(x = w * 0.12f, y = h * 0.85f)
                    lineTo(x = w * 0.06f, y = h * 0.28f)
                    lineTo(x = w * 0.33f, y = h * 0.55f)
                    lineTo(x = w * 0.50f, y = h * 0.12f)
                    lineTo(x = w * 0.67f, y = h * 0.55f)
                    lineTo(x = w * 0.94f, y = h * 0.28f)
                    lineTo(x = w * 0.88f, y = h * 0.85f)
                    close()
                }
                drawPath(path = crown, color = color)
            },
    )
}
