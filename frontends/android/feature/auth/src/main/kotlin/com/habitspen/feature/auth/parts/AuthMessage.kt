package com.habitspen.feature.auth.parts

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType

private const val OPEN_MS = 240

/** A short action under a message, such as **Send a new link**. */
internal class MessageAction(val text: String, val isEnabled: Boolean, val onClick: () -> Unit)

/**
 * The one line of news under the fields (`HpAuthMessage`): a mistake in the colour of deleting with
 * its [actions] below, or else a note with an info mark. TalkBack reads it when it appears.
 */
@Composable
internal fun AuthMessage(
    text: String?,
    isError: Boolean,
    modifier: Modifier = Modifier,
    actions: List<MessageAction> = emptyList(),
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = false) { if (text != null) liveRegion = LiveRegionMode.Polite }
            .animateContentSize(animationSpec = HpTheme.motion.motionTween(OPEN_MS)),
    ) {
        if (text != null) Body(text = text, isError = isError, actions = actions)
    }
}

@Composable
private fun Body(text: String, isError: Boolean, actions: List<MessageAction>) {
    val colors = HpTheme.colors
    Row(modifier = Modifier.padding(start = 4.dp, top = 10.dp, end = 4.dp)) {
        if (!isError) {
            HpIcon(HpUiIcons.INFO, modifier = Modifier.padding(top = 2.dp), size = 16.dp, tint = colors.accent)
            Spacer(modifier = Modifier.width(8.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = text,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = if (isError) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isError) colors.destructive else colors.ink,
                    lineHeightMultiple = 1.39f,
                ),
            )
            if (actions.isNotEmpty()) Actions(actions)
        }
    }
}

@Composable
private fun Actions(actions: List<MessageAction>) {
    Spacer(modifier = Modifier.height(6.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (action in actions) {
            AuthInlineAction(text = action.text, onClick = action.onClick, enabled = action.isEnabled)
        }
    }
}
