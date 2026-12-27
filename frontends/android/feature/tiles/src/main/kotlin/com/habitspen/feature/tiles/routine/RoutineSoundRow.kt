package com.habitspen.feature.tiles.routine

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpEqualizer
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.ui.soundHint
import com.habitspen.core.ui.soundName
import com.habitspen.feature.tiles.R

private const val PLAY_CHANGE_MS = 180
private const val TRIANGLE_LEFT = 0.25f
private const val TRIANGLE_TOP = 0.14f
private const val TRIANGLE_TIP = 0.88f

/** One sound: a tap chooses and plays it, the round button at its right only plays or stops. */
@Composable
internal fun SoundRow(
    sound: RoutineSound,
    selected: Boolean,
    playing: Boolean,
    onSelect: () -> Unit,
    onTry: () -> Unit,
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R18)
    val name = soundName(sound)
    val hint = soundHint(sound)
    val description = stringResource(R.string.tiles_sound_row, name, hint)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(color = if (selected) colors.raised else Color.Transparent, shape = shape)
            .border(width = 1.dp, color = if (selected) colors.raisedBorder else Color.Transparent, shape = shape)
            // The button's tap area reaches 2 dp past its circle: with it the circle is 6 dp from the edge.
            .hpInsideEdge(if (selected) 1.dp else 0.dp)
            .padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .hpPress(onClick = onSelect, pressedScale = 0.98f)
                .clearAndSetSemantics {
                    contentDescription = description
                    this.selected = selected
                    role = Role.RadioButton
                    onClick {
                        onSelect()
                        true
                    }
                }
                .defaultMinSize(minHeight = 58.dp)
                .padding(horizontal = HpSpace.M, vertical = HpSpace.S),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HpSpace.M),
        ) {
            ChoiceDot(selected = selected)
            Column(modifier = Modifier.weight(1f)) {
                BasicText(text = name, style = HpType.body(weight = FontWeight.Bold, color = colors.ink))
                BasicText(
                    text = hint,
                    style = HpType.body(sizeSp = 14f, weight = FontWeight.Medium, color = colors.muted),
                )
            }
        }
        if (sound != RoutineSound.SILENT) {
            PlayButton(name = name, playing = playing, onSelectedRow = selected, onClick = onTry)
        }
    }
}

@Composable
private fun ChoiceDot(selected: Boolean) {
    val colors = HpTheme.colors
    Box(
        modifier = Modifier
            .size(22.dp)
            .background(color = if (selected) colors.reverse else Color.Transparent, shape = CircleShape)
            .border(
                width = 2.dp,
                color = if (selected) Color.Transparent else colors.lineStrong,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(modifier = Modifier.size(8.dp).background(colors.reverseInk, CircleShape))
    }
}

@Composable
private fun PlayButton(name: String, playing: Boolean, onSelectedRow: Boolean, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val label = stringResource(if (playing) R.string.tiles_stop else R.string.tiles_play, name)
    val fill by animateColorAsState(
        targetValue = when {
            playing -> colors.accent
            onSelectedRow -> colors.surface
            else -> colors.raised
        },
        animationSpec = HpTheme.motion.motionTween(PLAY_CHANGE_MS),
        label = "PlayButton",
    )
    Box(
        modifier = Modifier
            .semantics { contentDescription = label }
            .hpPress(onClick = onClick, pressedScale = 0.93f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(color = fill, shape = CircleShape)
                .border(
                    width = 1.dp,
                    color = if (playing) Color.Transparent else colors.hairBorder,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (playing) HpEqualizer(color = colors.switchKnob) else PlayTriangle(color = colors.onSurfaceStrong)
        }
    }
}

@Composable
private fun PlayTriangle(color: Color) {
    Spacer(
        modifier = Modifier.size(14.dp).drawWithCache {
            val triangle = Path().apply {
                moveTo(x = size.width * TRIANGLE_LEFT, y = size.height * TRIANGLE_TOP)
                lineTo(x = size.width * TRIANGLE_TIP, y = size.height / 2f)
                lineTo(x = size.width * TRIANGLE_LEFT, y = size.height * (1f - TRIANGLE_TOP))
                close()
            }
            onDrawBehind { drawPath(path = triangle, color = color) }
        },
    )
}
