package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType

private const val SIDE_SHARE = 0.28f
private val SIDE_MIN_WIDTH = 72.dp
private const val SIDE_PRESSED_SCALE = 0.96f
private const val SAVE_PRESSED_SCALE = 0.92f

/** Low enough that a word at the largest text still fits its side of a 320 dp phone. */
private val SIDE_MIN_TEXT = 6.sp

/**
 * Editor sheet header (`HpEditorHeader`): a quiet Cancel, the centred title, the [saveLabel] pill
 * and a hairline under them. Each side gets at most a little over a quarter of the width; large
 * text shrinks to fit there, and so does the title.
 */
@Composable
public fun HpEditorHeader(
    title: String,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    saveEnabled: Boolean = true,
    saveLabel: String = stringResource(R.string.ds_save),
) {
    val colors = HpTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(modifier = Modifier.padding(start = 8.dp, top = 6.dp, end = 12.dp, bottom = 10.dp)) {
            val sideMax = max(a = SIDE_MIN_WIDTH, b = maxWidth * SIDE_SHARE)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CancelButton(maxWidth = sideMax, onClick = onCancel)
                BasicText(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = HpType.sp(18f)),
                    style = HpType.display(sizeSp = 18f, weight = FontWeight.SemiBold, color = colors.ink)
                        .copy(textAlign = TextAlign.Center),
                    modifier = Modifier.weight(1f).padding(horizontal = HpSpace.XS),
                )
                SaveButton(label = saveLabel, enabled = saveEnabled, maxWidth = sideMax, onClick = onSave)
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    }
}

@Composable
private fun CancelButton(maxWidth: Dp, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .widthIn(max = maxWidth)
            .hpPress(onClick = onClick, pressedScale = SIDE_PRESSED_SCALE)
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = HpSpace.M),
        contentAlignment = Alignment.Center,
    ) {
        SideLabel(text = stringResource(R.string.ds_cancel), weight = FontWeight.SemiBold, color = HpTheme.colors.muted)
    }
}

@Composable
private fun SaveButton(label: String, enabled: Boolean, maxWidth: Dp, onClick: () -> Unit) {
    val colors = HpTheme.colors
    Box(
        modifier = Modifier
            .widthIn(max = maxWidth)
            .hpPress(onClick = onClick, enabled = enabled, pressedScale = SAVE_PRESSED_SCALE)
            .wrapContentHeight()
            .defaultMinSize(minHeight = 42.dp)
            .background(
                color = if (enabled) colors.reverse else colors.line,
                shape = RoundedCornerShape(HpRadii.FULL),
            )
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        SideLabel(text = label, weight = FontWeight.Bold, color = if (enabled) colors.reverseInk else colors.muted)
    }
}

@Composable
private fun SideLabel(text: String, weight: FontWeight, color: Color) {
    BasicText(
        text = text,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = SIDE_MIN_TEXT, maxFontSize = HpType.sp(16f)),
        style = HpType.body(weight = weight, color = color),
    )
}
