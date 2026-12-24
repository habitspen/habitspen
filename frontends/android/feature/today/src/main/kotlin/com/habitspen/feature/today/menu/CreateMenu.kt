package com.habitspen.feature.today.menu

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpFloatingMenu
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.controls.hpSideInsets
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.ColorKey
import com.habitspen.feature.today.R

private const val OPEN_MS = 260
private const val CLOSE_MS = 200
private const val HABIT_DELAY_MS = 40f
private const val ROUTINE_DELAY_MS = 80f
private const val ROW_STROKE = 2f
private const val ROW_PRESSED = 0.97f
private const val FROM_SCALE = 0.92f
private val BUTTON_BOTTOM = 96.dp
private val MENU_BOTTOM = 164.dp

/** The menu's one clock, from 0 (closed) to 1 (open). */
@Stable
private class MenuClock {
    private val clock = Animatable(0f)
    var isClosing: Boolean by mutableStateOf(false)
        private set
    var isThere: Boolean by mutableStateOf(false)
        private set

    suspend fun follow(isOpen: Boolean, motion: HpMotion) {
        if (!isOpen && !isThere) return
        isClosing = !isOpen
        isThere = true
        clock.animateTo(
            targetValue = if (isOpen) 1f else 0f,
            animationSpec = motion.motionTween(if (isOpen) OPEN_MS else CLOSE_MS, easing = LinearEasing),
        )
        isThere = isOpen
    }

    /** Eased out over the first [share] of the way. */
    fun early(share: Float): Float = EaseOut.transform((clock.value / share).coerceAtMost(1f))

    fun opened(): Float {
        val eased = HpEasing.EaseSlide.transform(if (isClosing) 1f - clock.value else clock.value)
        return if (isClosing) 1f - eased else eased
    }

    fun row(delayMs: Float): Float =
        HpEasing.EaseSlide.transform(((clock.value * OPEN_MS - delayMs) / (OPEN_MS - delayMs)).coerceAtLeast(0f))
}

/** The Create menu over the whole screen, the tab bar included (`_CreateMenuOverlay`). */
@Composable
internal fun CreateMenu(
    isOpen: Boolean,
    onClose: () -> Unit,
    onNewRoutine: () -> Unit,
    onNewHabit: () -> Unit,
    bottomInset: Dp,
) {
    val motion = HpTheme.motion
    val clock = remember { MenuClock() }
    LaunchedEffect(isOpen, motion) { clock.follow(isOpen, motion) }
    if (!isOpen && !clock.isThere) return
    val scrim = HpTheme.colors.menuScrim
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(color = scrim, alpha = clock.early(share = 0.67f)) }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            )
            .clearAndSetSemantics {},
    )
    Box(modifier = Modifier.fillMaxSize().hpSideInsets().padding(end = 14.dp)) {
        MenuCard(
            clock = clock,
            onNewRoutine = onNewRoutine,
            onNewHabit = onNewHabit,
            modifier = Modifier.align(Alignment.BottomEnd).padding(start = 14.dp, bottom = MENU_BOTTOM + bottomInset),
        )
        CreateButton(
            isOpen = true,
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = BUTTON_BOTTOM + bottomInset)
                .graphicsLayer {
                    // It was pressed in when tapped and grows back from there.
                    val scale = if (clock.isClosing) 1f else FROM_SCALE + (1f - FROM_SCALE) * clock.early(share = 0.5f)
                    scaleX = scale
                    scaleY = scale
                },
            turn = clock::opened,
        )
    }
}

@Composable
private fun MenuCard(clock: MenuClock, onNewRoutine: () -> Unit, onNewHabit: () -> Unit, modifier: Modifier) {
    val colors = HpTheme.colors
    Column(
        modifier = modifier
            .widthIn(max = 268.dp)
            .fillMaxWidth()
            .graphicsLayer {
                val scale = FROM_SCALE + (1f - FROM_SCALE) * clock.opened()
                transformOrigin = TransformOrigin(pivotFractionX = 1f, pivotFractionY = 1f)
                scaleX = scale
                scaleY = scale
                alpha = clock.early(share = 0.6f)
            }
            .hpFloatingMenu(colors)
            .padding(8.dp),
    ) {
        BasicText(
            text = stringResource(R.string.today_create),
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 6.dp),
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.Bold,
                color = colors.muted,
                lineHeightMultiple = HpType.INHERITED_LINE,
            ),
        )
        MenuRow(
            icon = HpUiIcons.BELL,
            tint = HabitColors.forHabit(color = ColorKey.VIOLET, isDark = colors.isDark).color,
            title = stringResource(R.string.today_create_routine),
            subtitle = stringResource(R.string.today_create_routine_sub),
            onClick = onNewRoutine,
            modifier = Modifier.arriving { clock.row(ROUTINE_DELAY_MS) },
        )
        MenuRow(
            icon = HpUiIcons.PLUS,
            tint = HabitColors.forHabit(color = ColorKey.ORANGE, isDark = colors.isDark).color,
            title = stringResource(R.string.today_create_habit_row),
            subtitle = stringResource(R.string.today_create_habit_sub),
            onClick = onNewHabit,
            modifier = Modifier.arriving { clock.row(HABIT_DELAY_MS) },
        )
    }
}

private fun Modifier.arriving(share: () -> Float): Modifier = graphicsLayer {
    val t = share()
    alpha = t
    translationY = 8.dp.toPx() * (1f - t)
}

@Composable
private fun MenuRow(
    icon: HpIconName,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = HpTheme.colors
    val spoken = stringResource(R.string.today_create_row_cd, title, subtitle)
    Row(
        modifier = modifier
            .semantics { contentDescription = spoken }
            .hpPress(onClick = onClick, pressedScale = ROW_PRESSED, haptic = null)
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(
                    color = tint.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
                    shape = RoundedCornerShape(13.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(icon = icon, size = 20.dp, tint = tint, strokeWidth = ROW_STROKE)
        }
        Column(
            modifier = Modifier.weight(1f).padding(start = 12.dp).clearAndSetSemantics {},
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BasicText(
                text = title,
                style = HpType.body(
                    sizeSp = 16f,
                    weight = FontWeight.Bold,
                    color = colors.ink,
                    lineHeightMultiple = 1.2f,
                ),
            )
            BasicText(
                text = subtitle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.Medium,
                    color = colors.muted,
                    lineHeightMultiple = 1.25f,
                ),
            )
        }
        HpIcon(
            icon = HpUiIcons.CR,
            modifier = Modifier.padding(start = 6.dp),
            size = 18.dp,
            tint = colors.muted,
            strokeWidth = ROW_STROKE,
        )
    }
}
