package com.habitspen.feature.today.menu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpFloating
import com.habitspen.core.designsystem.controls.hpFloatingOpen
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.today.R

private const val PRESSED = 0.92f
private const val DONE_PRESSED = 0.94f
private const val STROKE = 2.2f
private const val QUARTER_CROSS = 45f

/** The round Create button. While [isOpen] it is a cross that closes the menu. */
@Composable
internal fun CreateButton(isOpen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, turn: () -> Float) {
    val colors = HpTheme.colors
    val spoken = stringResource(if (isOpen) R.string.today_create_close_cd else R.string.today_create)
    Box(
        modifier = modifier
            .semantics { contentDescription = spoken }
            .hpPress(onClick = onClick, pressedScale = PRESSED, haptic = if (isOpen) null else HapticTick.LIGHT)
            .size(56.dp)
            .then(if (isOpen) Modifier.hpFloatingOpen(colors) else Modifier.hpFloating(colors)),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = HpUiIcons.PLUS,
            modifier = Modifier.graphicsLayer { rotationZ = QUARTER_CROSS * turn() },
            size = 24.dp,
            tint = if (isOpen) colors.switchKnob else colors.accent,
            strokeWidth = STROKE,
        )
    }
}

/** Ends Edit layout. It stands where the Create button stood. */
@Composable
internal fun DoneButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val spoken = stringResource(R.string.today_done_cd)
    Row(
        modifier = modifier
            .semantics { contentDescription = spoken }
            .hpPress(onClick = onClick, pressedScale = DONE_PRESSED, haptic = null)
            .height(52.dp)
            .hpFloating(colors)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HpIcon(
            icon = HpUiIcons.CHECK,
            size = 19.dp,
            active = true,
            tint = colors.barAccent,
            accent = colors.barAccent,
            strokeWidth = STROKE,
        )
        BasicText(
            text = stringResource(R.string.today_done),
            modifier = Modifier.clearAndSetSemantics {},
            style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = colors.ink),
        )
    }
}
