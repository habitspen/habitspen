package com.habitspen.feature.today.routines

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpTickFace
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.resolveHabitIcon
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.model.HabitId
import com.habitspen.feature.today.R
import com.habitspen.feature.today.RoutineRow
import kotlin.math.roundToInt

private const val OPEN_MS = 320f
private const val ROW_DELAY_MS = 40f
private const val CLOSE_MS = 220f
private const val ROW_PRESSED = 0.98f
private const val ICON_FADE_MS = 200
private const val DISABLED = 0.38f

/** How far the rows of a card are folded open. */
@Stable
private class Fold(isOpen: Boolean) {
    /** The rows are there, also while they fold away. */
    var isThere: Boolean by mutableStateOf(isOpen)
        private set
    private var isClosing by mutableStateOf(false)

    /** Milliseconds since opening began, or left until closed. */
    private var clock by mutableFloatStateOf(Float.MAX_VALUE)
    private var wasOpen = isOpen

    suspend fun follow(isOpen: Boolean, rows: Int, motion: HpMotion) {
        if (isOpen == wasOpen) return
        wasOpen = isOpen
        isClosing = !isOpen
        if (motion.isFull) {
            val length = if (isOpen) OPEN_MS + (rows - 1).coerceAtLeast(0) * ROW_DELAY_MS else CLOSE_MS
            clock = if (isOpen) 0f else length
            isThere = true
            animate(
                initialValue = clock,
                targetValue = if (isOpen) length else 0f,
                animationSpec = motion.motionTween(length.roundToInt(), easing = LinearEasing),
            ) { value, _ -> clock = value }
        }
        isThere = isOpen
        clock = Float.MAX_VALUE
    }

    fun height(): Float = if (isClosing) {
        HpEasing.EaseInOutCubic.transform((clock / CLOSE_MS).coerceAtMost(1f))
    } else {
        HpEasing.EaseSlide.transform((clock / OPEN_MS).coerceAtMost(1f))
    }

    fun row(index: Int): Float {
        val raw = if (isClosing) clock / CLOSE_MS * 1.4f - 0.4f else (clock - index * ROW_DELAY_MS) / OPEN_MS
        return HpEasing.EaseTilt.transform(raw.coerceIn(minimumValue = 0f, maximumValue = 1f))
    }
}

/** The habits of an open card. They fold open one after the other, and away together. */
@Composable
internal fun CardRows(rows: List<RoutineRow>, isOpen: Boolean, isFuture: Boolean, onTick: (HabitId) -> Unit) {
    val motion = HpTheme.motion
    val fold = remember { Fold(isOpen) }
    LaunchedEffect(isOpen) { fold.follow(isOpen = isOpen, rows = rows.size, motion = motion) }
    if (!fold.isThere) return
    Column(
        modifier = Modifier
            // Cut off at the bottom only: a tick's halo may spread past the sides.
            .drawWithContent {
                val room = 40.dp.toPx()
                clipRect(left = -room, top = -room, right = size.width + room, bottom = size.height) {
                    this@drawWithContent.drawContent()
                }
            }
            .layout { measurable, constraints ->
                val content = measurable.measure(constraints)
                layout(width = content.width, height = (content.height * fold.height()).roundToInt()) {
                    content.place(x = 0, y = 0)
                }
            }
            .padding(top = 12.dp),
    ) {
        rows.forEachIndexed { index, row ->
            HabitRow(
                row = row,
                isFuture = isFuture,
                onTick = onTick,
                modifier = Modifier.graphicsLayer {
                    val shown = fold.row(index)
                    alpha = shown
                    translationY = 6.dp.toPx() * (1f - shown)
                },
            )
        }
    }
}

@Composable
private fun HabitRow(row: RoutineRow, isFuture: Boolean, onTick: (HabitId) -> Unit, modifier: Modifier) {
    val colors = HpTheme.colors
    val own = HabitColors.forHabit(color = row.color, isDark = colors.isDark).color
    val spoken = stringResource(if (row.done) R.string.today_row_done_cd else R.string.today_row_open_cd, row.name)
    Column(modifier = modifier) {
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.lineStrong.copy(alpha = 0.7f)))
        Row(
            modifier = Modifier
                .semantics {
                    contentDescription = spoken
                    toggleableState = if (row.done) ToggleableState.On else ToggleableState.Off
                }
                .hpPress(
                    onClick = { onTick(row.id) },
                    enabled = !isFuture,
                    pressedScale = ROW_PRESSED,
                    haptic = null,
                    role = Role.Checkbox,
                )
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowIcon(row = row, own = own)
            BasicText(
                text = row.name,
                modifier = Modifier.weight(1f).padding(start = 10.dp, end = 12.dp).clearAndSetSemantics {},
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = HpType.body(
                    sizeSp = 15f,
                    weight = FontWeight.Medium,
                    color = colors.ink,
                    lineHeightMultiple = HpType.INHERITED_LINE,
                ).forName(row.name),
            )
            HpTickFace(
                done = row.done,
                modifier = Modifier.graphicsLayer { alpha = if (isFuture) DISABLED else 1f },
                diameter = 32.dp,
                activeColor = own,
            )
        }
    }
}

@Composable
private fun RowIcon(row: RoutineRow, own: Color) {
    val ground by animateColorAsState(
        targetValue = own.copy(alpha = if (row.done) 0.24f else 0.14f),
        animationSpec = HpTheme.motion.fade(ICON_FADE_MS),
        label = "row icon",
    )
    Box(
        modifier = Modifier.size(32.dp).background(color = ground, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = resolveHabitIcon(icon = row.icon, kind = row.kind, color = row.color),
            size = 18.dp,
            active = row.done,
            tint = own,
            fillColor = own.copy(alpha = 0.25f),
            accent = own,
        )
    }
}
