package com.habitspen.feature.journal.writer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.model.Mood
import com.habitspen.core.ui.journal.moodLook
import com.habitspen.feature.journal.R

private const val WASH_LIGHT = 0.12f
private const val WASH_DARK = 0.20f
private const val EDGE = 0.45f

/** One choice of a panel; the picked one is filled. */
// Reason: a pill's words, its state, what stands beside them and its action are one public contract.
@Suppress("LongParameterList")
@Composable
internal fun PanelPill(
    label: String,
    isPicked: Boolean,
    dot: Color? = null,
    hasCheck: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = HpTheme.colors
    PillButton(
        spoken = label,
        isPicked = isPicked,
        ground = if (isPicked) colors.reverse else colors.surface,
        edge = if (isPicked) null else colors.hairBorder,
        onClick = onClick,
    ) {
        val ink = if (isPicked) colors.reverseInk else colors.ink
        if (dot != null) {
            Box(Modifier.size(8.dp).background(dot, CircleShape))
            Spacer(Modifier.width(7.dp))
        }
        Words(text = label, ink = ink, modifier = Modifier.weight(1f, fill = false))
        if (hasCheck) {
            Spacer(Modifier.width(6.dp))
            HpIcon(icon = HpUiIcons.CHECK, size = 14.dp, tint = ink)
        }
    }
}

/** A chip of the **More** panel: lit while something of its kind is attached. */
// Reason: a chip's picture, its words, its state and its action are one public contract.
@Suppress("LongParameterList")
@Composable
internal fun MoreChip(icon: HpIconName, label: String, isOn: Boolean, spoken: String = label, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val wash = colors.accent.copy(alpha = if (colors.isDark) WASH_DARK else WASH_LIGHT)
    PillButton(
        spoken = spoken,
        isPicked = isOn,
        ground = if (isOn) wash else colors.surface,
        edge = if (isOn) colors.accent.copy(alpha = EDGE) else colors.hairBorder,
        onClick = onClick,
    ) {
        val ink = if (isOn) colors.accentText else colors.ink
        HpIcon(icon = icon, size = 17.dp, tint = ink)
        Spacer(Modifier.width(7.dp))
        Words(text = label, ink = ink)
    }
}

/** A mood to pick, in its own colours once picked. */
@Composable
internal fun MoodPill(mood: Mood, name: String, isPicked: Boolean, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val look = moodLook(mood, colors.isDark)
    PillButton(
        spoken = stringResource(R.string.journal_mood_spoken, name),
        isPicked = isPicked,
        ground = if (isPicked) look.tint else colors.surface,
        edge = if (isPicked) look.text else colors.hairBorder,
        edgeWidth = if (isPicked) 1.5.dp else 1.dp,
        onClick = onClick,
    ) {
        Words(text = name, ink = if (isPicked) look.text else colors.ink, weight = FontWeight.Bold)
    }
}

/** A pill of at least 38 dp inside a target of 48. */
// Reason: a pill's words for a screen reader, its state, its colours and its action.
@Suppress("LongParameterList")
@Composable
private fun PillButton(
    spoken: String,
    isPicked: Boolean,
    ground: Color,
    edge: Color?,
    onClick: () -> Unit,
    edgeWidth: Dp = 1.dp,
    content: @Composable RowScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .semantics(mergeDescendants = true) {
                contentDescription = spoken
                selected = isPicked
            }
            .hpPress(onClick = onClick)
            // With large text a pill outgrows its target, and two lines of them would touch.
            .padding(vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        val border = if (edge == null) Modifier else Modifier.border(edgeWidth, edge, CircleShape)
        Row(
            modifier = Modifier
                .background(color = ground, shape = CircleShape)
                .then(border)
                .defaultMinSize(minHeight = 38.dp)
                .hpInsideEdge()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
private fun Words(text: String, ink: Color, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.SemiBold) {
    BasicText(
        text = text,
        modifier = modifier,
        style = HpType.body(sizeSp = 14f, weight = weight, color = ink).forName(text),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
