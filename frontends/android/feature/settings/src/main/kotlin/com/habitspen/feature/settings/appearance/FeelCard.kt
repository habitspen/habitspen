package com.habitspen.feature.settings.appearance

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.core.data.Appearance
import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.designsystem.controls.HpSwitch
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.motion.rememberHpHaptics
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.isLargeText
import com.habitspen.feature.settings.page.settingsCard

private val SEGMENT_WIDTH = 224.dp
private const val GLIDE_MS = 300
private const val LABEL_FADE_MS = 200
private val SWITCH_INSET = 4.dp
private val HALF_HEIGHT = 40.dp
private val LABEL_MIN_SP = 9.sp
private const val LABEL_SP = 14f

/** Celebrations, motion, and the tick under the finger. */
@Composable
internal fun FeelCard(appearance: Appearance, onChoose: (DeviceSetting) -> Unit, modifier: Modifier = Modifier) {
    val tick = rememberHpHaptics(enabled = true)
    Column(modifier = modifier.fillMaxWidth().settingsCard(HpTheme.colors)) {
        SwitchRow(
            title = stringResource(R.string.settings_celebrate),
            line = stringResource(R.string.settings_celebrate_line),
            checked = appearance.celebrations,
            onCheckedChange = { onChoose(DeviceSetting.Celebrations(it)) },
        )
        FeelLine()
        MotionRow(isReduced = appearance.reduceMotion, onSelect = { onChoose(DeviceSetting.ReduceMotion(it)) })
        FeelLine()
        SwitchRow(
            title = stringResource(R.string.settings_vibrate),
            line = stringResource(R.string.settings_vibrate_line),
            checked = appearance.haptics,
            onCheckedChange = { isOn ->
                onChoose(DeviceSetting.Haptics(isOn))
                // Felt once, so that it is known what was switched on.
                if (isOn) tick.light()
            },
        )
    }
}

@Composable
private fun FeelLine() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .height(1.dp)
            .background(HpTheme.colors.line),
    )
}

@Composable
private fun SwitchRow(title: String, line: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = HpTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 18.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            BasicText(text = title, style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.ink))
            BasicText(text = line, style = HpType.body(sizeSp = 14f, color = colors.muted))
        }
        HpSwitch(checked = checked, onCheckedChange = onCheckedChange, contentDescription = title)
    }
}

/**
 * *Match device* or *Reduce*. The knob glides also towards **Reduce**, where everything else
 * only fades, and stands at once only when Android's animations are removed.
 */
@Composable
private fun MotionRow(isReduced: Boolean, onSelect: (Boolean) -> Unit) {
    val motion = HpTheme.motion
    val glide = remember(motion) { if (motion.isNone) motion else HpMotion(level = MotionLevel.FULL) }
    val position = animateFloatAsState(
        targetValue = if (isReduced) 1f else 0f,
        animationSpec = glide.slide(durationMs = GLIDE_MS, easing = HpEasing.NavGlide),
        label = "MotionKnob",
    )
    val isLarge = isLargeText()
    val title = stringResource(R.string.settings_motion)
    val options = listOf(
        stringResource(R.string.settings_motion_match),
        stringResource(R.string.settings_motion_reduce),
    )
    val choice: @Composable (Modifier) -> Unit = { place ->
        MotionSwitch(
            options = options,
            chosen = if (isReduced) 1 else 0,
            onSelect = { onSelect(it == 1) },
            position = { position.value },
            fade = glide,
            modifier = place,
        )
    }
    val name: @Composable (Modifier) -> Unit = { place ->
        BasicText(
            text = title,
            modifier = place,
            style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = HpTheme.colors.ink),
        )
    }
    val padding = Modifier.fillMaxWidth().padding(start = 18.dp, top = 14.dp, end = 14.dp, bottom = 14.dp)
    if (isLarge) {
        Column(modifier = padding) {
            name(Modifier.padding(bottom = 10.dp))
            choice(Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier = padding, verticalAlignment = Alignment.CenterVertically) {
            name(Modifier.weight(1f))
            choice(Modifier.width(SEGMENT_WIDTH))
        }
    }
}

/**
 * The Motion row's own small switch, as in today's app: a lined track, a dark pill under the
 * choice, and no shrinking under the finger.
 */
@Composable
private fun MotionSwitch(
    options: List<String>,
    chosen: Int,
    onSelect: (Int) -> Unit,
    position: () -> Float,
    fade: HpMotion,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.FULL)
    Box(
        modifier = modifier
            .background(color = if (colors.isGlass) colors.surface else colors.background, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .padding(SWITCH_INSET),
    ) {
        Box(modifier = Modifier.matchParentSize(), contentAlignment = Alignment.CenterStart) {
            val pill = Modifier
                .fillMaxWidth(1f / options.size)
                .fillMaxHeight()
                .graphicsLayer { translationX = size.width * position() }
                .background(color = colors.reverse, shape = shape)
            Box(modifier = if (colors.isGlass) pill.border(1.dp, colors.raisedBorder, shape) else pill)
        }
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)) {
            options.forEachIndexed { index, label ->
                val ink by animateColorAsState(
                    targetValue = if (index == chosen) colors.reverseInk else colors.muted,
                    animationSpec = fade.fade(durationMs = LABEL_FADE_MS),
                    label = "MotionLabel",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics {
                            this.selected = index == chosen
                            this.role = Role.Tab
                        }
                        .hpPress(
                            onClick = { onSelect(index) },
                            pressedScale = 1f,
                            minTapSize = HALF_HEIGHT,
                            role = Role.Tab,
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = label,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = LABEL_MIN_SP,
                            maxFontSize = HpType.sp(LABEL_SP),
                        ),
                        style = HpType.body(sizeSp = LABEL_SP, weight = FontWeight.Bold, color = ink),
                    )
                }
            }
        }
    }
}
