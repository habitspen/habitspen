package com.habitspen.feature.journal.writer

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.domain.journal.TextMark
import com.habitspen.feature.journal.R

private const val TINT_MS = 160
private const val TINT_LIGHT = 0.14f
private const val TINT_DARK = 0.22f

/** **B**, *I*, U and, apart from them, **…** for what can be attached. */
@Composable
internal fun Toolbar(
    field: RichField,
    state: WriterUiState,
    onMark: (TextMark) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(HpTheme.colors.line))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (mark in TextMark.entries) {
                ToolButton(
                    icon = iconOf(mark),
                    spoken = stringResource(nameOf(mark)),
                    isOn = field.isOn(mark),
                    onClick = { onMark(mark) },
                )
            }
            Spacer(Modifier.weight(1f))
            val moreOpen = state.panel in MORE_PANELS
            ToolButton(
                icon = HpUiIcons.MORE_HORIZONTAL,
                spoken = stringResource(R.string.journal_more),
                isOn = moreOpen,
                onClick = onMore,
                hasDot = state.hasExtras && !moreOpen,
            )
        }
    }
}

/** The panels reached through **…**, which stays lit while one of them is open. */
private val MORE_PANELS = setOf(WriterPanel.MORE, WriterPanel.MOOD, WriterPanel.LINK, WriterPanel.PROMPT)

private fun iconOf(mark: TextMark): HpIconName = when (mark) {
    TextMark.BOLD -> HpUiIcons.BOLD
    TextMark.ITALIC -> HpUiIcons.ITALIC
    TextMark.UNDERLINE -> HpUiIcons.UNDERLINE
}

private fun nameOf(mark: TextMark): Int = when (mark) {
    TextMark.BOLD -> R.string.journal_bold
    TextMark.ITALIC -> R.string.journal_italic
    TextMark.UNDERLINE -> R.string.journal_underline
}

// Reason: a tool's picture, its name, its state and its action are one public contract.
@Suppress("LongParameterList")
@Composable
private fun ToolButton(icon: HpIconName, spoken: String, isOn: Boolean, onClick: () -> Unit, hasDot: Boolean = false) {
    val colors = HpTheme.colors
    val wash = colors.accent.copy(alpha = if (colors.isDark) TINT_DARK else TINT_LIGHT)
    val ground: Color by animateColorAsState(
        targetValue = if (isOn) wash else wash.copy(alpha = 0f),
        animationSpec = HpTheme.motion.slide(durationMs = TINT_MS),
        label = "ToolGround",
    )
    Box(
        modifier = Modifier
            .semantics(mergeDescendants = true) {
                contentDescription = spoken
                selected = isOn
            }
            .hpPress(onClick = onClick, pressedScale = 0.92f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(width = 40.dp, height = 36.dp).background(ground, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Box {
                HpIcon(
                    icon = icon,
                    size = 19.dp,
                    tint = if (isOn) colors.accentText else colors.onSurfaceStrong,
                    strokeWidth = 2f,
                )
                if (hasDot) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 4.dp, y = (-2).dp)
                            .size(6.dp)
                            .background(colors.accent, CircleShape),
                    )
                }
            }
        }
    }
}
