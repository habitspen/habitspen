package com.habitspen.app.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.app.R
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconMotionState
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpShadows
import com.habitspen.core.designsystem.theme.hpTopHighlight

private val PILL_WIDTH: Dp = 52.dp
private val PILL_HEIGHT: Dp = 30.dp
private val PILL_RADIUS: Dp = 15.dp
private val BLUR_STRIP_HEIGHT: Dp = 120.dp
private const val BAR_MAX_FONT_SCALE = 1.3f
private const val BAR_ICON_DP = 23
private const val BAR_LABEL_SP = 14f
private const val BAR_LABEL_MIN_SP = 10f
private const val BAR_PADDING_H = 4
private const val PILL_TOP_OFFSET_DP = 10
private const val KNOB_SLIDE_UNITS = 7f
private const val TILES_PART_COUNT = 4
private const val TILES_STAGGER = 0.1f
private const val TILES_SPAN = 0.7f
private const val TILES_MIN_SCALE = 0.48f
private const val TILES_SCALE_SPAN = 0.52f
private const val STATS_BAR_COUNT = 3
private const val STATS_STAGGER = 0.12f
private const val STATS_SPAN = 0.76f
private const val STATS_MIN_SCALE = 0.55f
private const val STATS_SCALE_SPAN = 0.45f

/** Total bottom clearance content should reserve above the floating bar. */
public val HpBottomBarTotalClearance: Dp = HpSpace.BOTTOM_BAR_HEIGHT + HpSpace.BOTTOM_BAR_INSET * 2

/**
 * 120 dp vertical bottom gradient wash painted behind [HpBottomBar] (`HpBottomBarBlurStrip`).
 */
@Composable
public fun HpBottomBarBlurStrip(modifier: Modifier = Modifier) {
    val wash = HpTheme.colors.navBlurWash
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(BLUR_STRIP_HEIGHT)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, wash),
                ),
            ),
    )
}

/**
 * Floating 5-tab navigation bar (`home_shell.dart`, stage-b.md §7):
 * - 68 dp tall, 12 dp inset, max 440 dp wide, radius 26 dp, 52×30 dp raised sliding indicator pill.
 * - Matches Flutter's `srf` / `sheetBg` bar surface, `raise` indicator pill, `on2` / `off` tints,
 *   and `navFill` / `acc` icon fills across all four themes.
 * - Bar labels cap text scale at 1.3× and scale down cleanly so all 5 tabs fit without clipping.
 * - Full hit shield blocks taps from leaking to content underneath the bar zone.
 * - Continuous [positionProvider] is read strictly inside `graphicsLayer` (S1).
 */
@Composable
public fun HpBottomBar(
    selectedTab: HomeTab,
    positionProvider: () -> Float,
    onSelectTab: (HomeTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val density = LocalDensity.current
    val cappedDensity = remember(density) {
        Density(
            density = density.density,
            fontScale = density.fontScale.coerceAtMost(BAR_MAX_FONT_SCALE),
        )
    }
    var barWidthPx by remember { mutableIntStateOf(0) }
    val shape = RoundedCornerShape(HpRadii.R26)
    val barFill = if (colors.isGlass) colors.sheetBackground else colors.surface
    val tabs = HomeTab.entries

    Box(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(Unit) { detectTapGestures {} },
        contentAlignment = Alignment.BottomCenter,
    ) {
        HpBottomBarBlurStrip()
        CompositionLocalProvider(LocalDensity provides cappedDensity) {
            Box(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = HpSpace.BOTTOM_BAR_INSET, vertical = HpSpace.BOTTOM_BAR_INSET)
                    .widthIn(max = HpSpace.BOTTOM_BAR_MAX_WIDTH)
                    .fillMaxWidth()
                    .heightIn(min = HpSpace.BOTTOM_BAR_HEIGHT)
                    .hpShadows(shadows = colors.barShadows, shape = shape)
                    .background(color = barFill, shape = shape)
                    .border(width = 1.dp, color = colors.hairBorder, shape = shape)
                    .hpTopHighlight(color = colors.hairTopHighlight, cornerRadius = HpRadii.R26)
                    .padding(horizontal = BAR_PADDING_H.dp)
                    .onSizeChanged { barWidthPx = it.width },
            ) {
                SlidingNavPill(
                    barWidthPx = barWidthPx,
                    tabCount = tabs.size,
                    positionProvider = positionProvider,
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    tabs.forEachIndexed { idx, tab ->
                        BottomBarTabItem(
                            tab = tab,
                            index = idx,
                            totalCount = tabs.size,
                            isSelected = tab == selectedTab,
                            onClick = { onSelectTab(tab) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SlidingNavPill(barWidthPx: Int, tabCount: Int, positionProvider: () -> Float) {
    if (barWidthPx <= 0 || tabCount <= 0) return
    val colors = HpTheme.colors
    val density = LocalDensity.current
    val pillWidthPx = with(density) { PILL_WIDTH.toPx() }
    val topOffsetPx = with(density) { PILL_TOP_OFFSET_DP.dp.toPx() }
    val slotWidth = barWidthPx.toFloat() / tabCount
    val pillShape = RoundedCornerShape(PILL_RADIUS)

    Box(
        modifier = Modifier
            .size(width = PILL_WIDTH, height = PILL_HEIGHT)
            .graphicsLayer {
                val clamped = positionProvider().coerceIn(
                    minimumValue = 0f,
                    maximumValue = (tabCount - 1).toFloat(),
                )
                translationX = clamped * slotWidth + (slotWidth - pillWidthPx) / 2f
                translationY = topOffsetPx
            }
            .hpShadows(shadows = colors.raisedShadows, shape = pillShape)
            .background(color = colors.raised, shape = pillShape)
            .border(width = 1.dp, color = colors.raisedBorder, shape = pillShape)
            .hpTopHighlight(color = colors.raisedTopHighlight, cornerRadius = PILL_RADIUS),
    )
}

@Composable
private fun BottomBarTabItem(
    tab: HomeTab,
    index: Int,
    totalCount: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val label = stringResource(tab.labelRes)
    val cd = stringResource(R.string.app_tab_cd_format, label, index + 1, totalCount)
    val animProgress = remember { Animatable(1f) }
    val interactionSource = remember { MutableInteractionSource() }

    LaunchedEffect(isSelected) {
        if (isSelected && motion.isFull) {
            animProgress.snapTo(0f)
            animProgress.animateTo(
                targetValue = 1f,
                animationSpec = motion.motionTween(durationMs = tab.iconMotionMs, easing = HpEasing.EaseOut),
            )
        } else {
            animProgress.snapTo(1f)
        }
    }

    val tint = if (isSelected) colors.onSurfaceStrong else colors.offSurface
    Column(
        modifier = modifier
            .semantics(mergeDescendants = true) {
                contentDescription = cd
                selected = isSelected
                role = Role.Tab
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(top = 10.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TabIconBox(
            tab = tab,
            isSelected = isSelected,
            tint = tint,
            progressProvider = { animProgress.value },
        )
        BasicText(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = BAR_LABEL_MIN_SP.sp, maxFontSize = BAR_LABEL_SP.sp),
            style = HpType.body(
                sizeSp = BAR_LABEL_SP,
                weight = FontWeight.SemiBold,
                color = tint,
            ),
        )
    }
}

@Composable
private fun TabIconBox(tab: HomeTab, isSelected: Boolean, tint: Color, progressProvider: () -> Float) {
    val colors = HpTheme.colors
    Box(
        modifier = Modifier.size(width = PILL_WIDTH, height = PILL_HEIGHT),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = tab.icon,
            size = BAR_ICON_DP.dp,
            active = isSelected,
            tint = tint,
            fillColor = colors.navFill,
            accent = colors.accent,
            motionStateProvider = {
                if (isSelected) tabIconMotionState(tab = tab, t = progressProvider()) else null
            },
        )
    }
}

private fun tabIconMotionState(tab: HomeTab, t: Float): HpIconMotionState = when (tab) {
    HomeTab.TODAY -> HpIconMotionState(koDraw = HpEasing.EaseTilt.transform(t))

    HomeTab.TILES -> HpIconMotionState(
        dpScales = List(TILES_PART_COUNT) { idx ->
            val local = ((t - idx * TILES_STAGGER) / TILES_SPAN).coerceIn(minimumValue = 0f, maximumValue = 1f)
            TILES_MIN_SCALE + TILES_SCALE_SPAN * HpEasing.SpringPop.transform(local)
        },
    )

    HomeTab.JOURNAL -> HpIconMotionState(ribbonClip = HpEasing.EaseOut.transform(t))

    HomeTab.STATS -> HpIconMotionState(
        barScales = List(STATS_BAR_COUNT) { idx ->
            val local = ((t - idx * STATS_STAGGER) / STATS_SPAN).coerceIn(minimumValue = 0f, maximumValue = 1f)
            STATS_MIN_SCALE + STATS_SCALE_SPAN * HpEasing.SpringPop.transform(local)
        },
    )

    HomeTab.SETTINGS -> {
        val eased = HpEasing.SpringKnob.transform(t)
        HpIconMotionState(
            knob1Dx = -KNOB_SLIDE_UNITS * (1f - eased),
            knob2Dx = KNOB_SLIDE_UNITS * (1f - eased),
        )
    }
}
