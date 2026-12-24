package com.habitspen.feature.settings.appearance

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.data.Appearance
import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.designsystem.controls.HpSegmented
import com.habitspen.core.designsystem.controls.HpSwitch
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.motion.rememberHpHaptics
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.isLargeText
import com.habitspen.feature.settings.page.settingsCard

private val SEGMENT_WIDTH = 224.dp
private const val GLIDE_MS = 300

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
            .padding(start = 18.dp)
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
        HpSegmented(
            options = options,
            selectedIndex = if (isReduced) 1 else 0,
            onSelect = { onSelect(it == 1) },
            modifier = place,
            position = { position.value },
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
