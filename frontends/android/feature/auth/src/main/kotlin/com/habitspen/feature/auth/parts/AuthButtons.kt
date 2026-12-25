package com.habitspen.feature.auth.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSpinner
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.ui.ScaleDown

private val MAIN_HEIGHT = 60.dp
private val MAIN_CORNERS = 30.dp
private val SECOND_HEIGHT = 48.dp
private val SECOND_CORNERS = 24.dp
private const val MARK_STROKE = 2.6f

/** What stands behind the words of the big button. */
internal enum class Trailing { ARROW, SPINNER, TICK }

/**
 * The big reversed button (`HpMainButton`): 60 high, with an arrow that turns into a spinner or a
 * tick. While it can't be pressed it is grey. [spoken] is what TalkBack says; [label] draws it,
 * with [AuthMainLabel] unless it moves.
 */
@Composable
internal fun AuthMainButton(
    spoken: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailing: Trailing = Trailing.ARROW,
    label: @Composable () -> Unit = { AuthMainLabel(text = spoken, enabled = enabled, trailing = trailing) },
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(MAIN_CORNERS)
    val grey = !enabled && trailing == Trailing.ARROW
    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = spoken }
            .hpPress(onClick = onClick, enabled = enabled && trailing == Trailing.ARROW, pressedScale = 0.97f)
            .background(color = if (grey) colors.line else colors.reverse, shape = shape)
            .then(
                if (!grey && colors.isDark) {
                    Modifier
                        .border(width = 1.dp, color = colors.raisedBorder, shape = shape)
                        .hpTopHighlight(colors.raisedTopHighlight, MAIN_CORNERS)
                } else {
                    Modifier
                },
            )
            // Not `defaultMinSize`: the press has set the least 48 dp by then, and it would do nothing.
            .heightIn(min = MAIN_HEIGHT)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        label()
    }
}

/** The words of the big button and the mark behind them, never wrapped. */
@Composable
internal fun AuthMainLabel(text: String, enabled: Boolean, trailing: Trailing) {
    val colors = HpTheme.colors
    val grey = !enabled && trailing == Trailing.ARROW
    ScaleDown {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = text,
                style = HpType.display(
                    sizeSp = 18f,
                    weight = FontWeight.Medium,
                    color = if (grey) colors.muted else colors.reverseInk,
                ),
                maxLines = 1,
            )
            Spacer(modifier = Modifier.width(10.dp))
            val mark = if (grey) colors.muted else colors.accent
            when (trailing) {
                Trailing.ARROW -> HpIcon(HpUiIcons.ARROW, size = 20.dp, tint = mark, strokeWidth = MARK_STROKE)

                Trailing.TICK -> HpIcon(HpUiIcons.CHECK, size = 20.dp, tint = mark, strokeWidth = MARK_STROKE)

                Trailing.SPINNER -> Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    HpSpinner(size = 18.dp, strokeWidth = 2.3.dp, color = mark)
                }
            }
        }
    }
}

/** The quieter pill of 48 (`HpSecondaryButton`). */
@Composable
internal fun AuthSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(SECOND_CORNERS)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .hpPress(onClick = onClick, enabled = enabled, pressedScale = 0.97f)
            .background(color = if (enabled) colors.card else colors.line, shape = shape)
            .then(
                if (enabled && colors.isDark) {
                    Modifier
                        .border(width = 1.dp, color = colors.hairBorder, shape = shape)
                        .hpTopHighlight(colors.hairTopHighlight, SECOND_CORNERS)
                } else {
                    Modifier
                },
            )
            .defaultMinSize(minHeight = SECOND_HEIGHT)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = text,
            style = HpType.body(
                sizeSp = 16f,
                weight = FontWeight.SemiBold,
                color = if (enabled) colors.ink else colors.muted,
                textAlign = TextAlign.Center,
            ),
        )
    }
}

/** A short action written in the accent colour (`HpInlineAction`). */
@Composable
internal fun AuthInlineAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = HpTheme.colors
    Box(
        modifier = modifier
            .hpPress(onClick = onClick, enabled = enabled, pressedScale = 0.96f)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            text = text,
            style = HpType.label(sizeSp = 15f, color = if (enabled) colors.accentText else colors.muted),
        )
    }
}
