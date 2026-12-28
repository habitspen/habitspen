package com.habitspen.app.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import com.habitspen.core.designsystem.controls.hpSideInsets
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
private const val BAR_LABEL_SP = 14f
private const val BAR_LABEL_MIN_SP = 10f
private const val BAR_LABEL_LINE = 1.15f
private const val BAR_PADDING_H = 4
private const val PILL_TOP_OFFSET_DP = 10
private const val WASH_MIDDLE_STOP = 0.28f
private const val WASH_MIDDLE_ALPHA = 0.45f
private const val WASH_FULL_STOP = 0.70f
private const val TAB_COLOUR_MS = 250

/**
 * What content should reserve at the bottom: the floating bar, its margins, and the system bar
 * under them (with three buttons that is most of a row of a list).
 */
@Composable
public fun hpBottomBarClearance(): Dp = HpSpace.BOTTOM_BAR_HEIGHT + HpSpace.BOTTOM_BAR_INSET * 2 +
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * Bottom gradient wash, 120 dp above the system bar, painted behind [HpBottomBar] (`HpBottomBarBlurStrip`).
 */
@Composable
public fun HpBottomBarBlurStrip(modifier: Modifier = Modifier) {
    val wash = HpTheme.colors.navBlurWash
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsBottomHeight(WindowInsets.navigationBars.add(WindowInsets(bottom = BLUR_STRIP_HEIGHT)))
            .background(
                brush = Brush.verticalGradient(
                    0f to wash.copy(alpha = 0f),
                    WASH_MIDDLE_STOP to wash.copy(alpha = wash.alpha * WASH_MIDDLE_ALPHA),
                    WASH_FULL_STOP to wash,
                    1f to wash,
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
 * - A hit shield from the bar's top edge down stops taps and swipes from reaching the page; the
 *   gradient above it lets them through.
 * - Continuous [positionProvider] is read strictly inside `graphicsLayer` (S1).
 */
@Composable
public fun HpBottomBar(
    selectedTab: HomeTab,
    positionProvider: () -> Float,
    onSelectTab: (HomeTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val cappedDensity = remember(density) {
        Density(
            density = density.density,
            fontScale = density.fontScale.coerceAtMost(BAR_MAX_FONT_SCALE),
        )
    }
    var barWidthPx by remember { mutableIntStateOf(0) }
    val tabs = HomeTab.entries

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        HpBottomBarBlurStrip()
        CompositionLocalProvider(LocalDensity provides cappedDensity) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures {} }
                    .navigationBarsPadding()
                    .hpSideInsets()
                    .padding(horizontal = HpSpace.BOTTOM_BAR_INSET)
                    .wrapContentWidth()
                    .widthIn(max = HpSpace.BOTTOM_BAR_MAX_WIDTH)
                    .fillMaxWidth()
                    .heightIn(min = HpSpace.BOTTOM_BAR_HEIGHT + HpSpace.BOTTOM_BAR_INSET),
            ) {
                // The bar floats 12 above the edge; the tabs take the taps of that strip too.
                BarGround(Modifier.matchParentSize().padding(bottom = HpSpace.BOTTOM_BAR_INSET))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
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
}

@Composable
private fun BarGround(modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R26)
    Box(
        modifier = modifier
            .hpShadows(shadows = colors.barShadows, shape = shape)
            .background(color = if (colors.isGlass) colors.sheetBackground else colors.surface, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .hpTopHighlight(color = colors.hairTopHighlight, cornerRadius = HpRadii.R26),
    )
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
    val interactionSource = remember { MutableInteractionSource() }

    val tint by animateColorAsState(
        targetValue = if (isSelected) colors.onSurfaceStrong else colors.offSurface,
        animationSpec = motion.fade(durationMs = TAB_COLOUR_MS, easing = HpEasing.NavGlide),
        label = "tab colour",
    )
    Column(
        modifier = modifier
            .semantics(mergeDescendants = true) {
                contentDescription = cd
                selected = isSelected
                role = Role.Tab
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(top = 10.dp, bottom = 9.dp + HpSpace.BOTTOM_BAR_INSET),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TabIcon(
            tab = tab,
            isSelected = isSelected,
            tint = tint,
            interactionSource = interactionSource,
            modifier = Modifier.size(width = PILL_WIDTH, height = PILL_HEIGHT),
        )
        BasicText(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = BAR_LABEL_MIN_SP.sp, maxFontSize = HpType.sp(BAR_LABEL_SP)),
            style = HpType.body(
                sizeSp = BAR_LABEL_SP,
                weight = FontWeight.SemiBold,
                color = tint,
                lineHeightMultiple = BAR_LABEL_LINE,
            ),
            // The tab's description already says it.
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}
