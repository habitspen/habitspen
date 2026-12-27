package com.habitspen.feature.settings.ai

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.OutlinePill
import com.habitspen.feature.settings.page.SettingsSection
import com.habitspen.feature.settings.page.settingsCard

private val PILL = 40.dp

private class Guide(
    @StringRes val label: Int,
    @StringRes val summary: Int,
    @ArrayRes val steps: Int,
)

private val guides = listOf(
    Guide(
        label = R.string.settings_ai_claude,
        summary = R.string.settings_ai_claude_line,
        steps = R.array.settings_ai_claude_steps,
    ),
    Guide(
        label = R.string.settings_ai_chatgpt,
        summary = R.string.settings_ai_chatgpt_line,
        steps = R.array.settings_ai_chatgpt_steps,
    ),
    Guide(
        label = R.string.settings_ai_cursor,
        summary = R.string.settings_ai_cursor_line,
        steps = R.array.settings_ai_cursor_steps,
    ),
    Guide(
        label = R.string.settings_ai_antigravity,
        summary = R.string.settings_ai_antigravity_line,
        steps = R.array.settings_ai_antigravity_steps,
    ),
    Guide(
        label = R.string.settings_ai_other,
        summary = R.string.settings_ai_other_line,
        steps = R.array.settings_ai_other_steps,
    ),
)

/** **Server URL** and the button that copies it. */
@Composable
internal fun ServerSection(url: String, onCopy: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    SettingsSection(
        title = stringResource(R.string.settings_ai_server),
        description = stringResource(R.string.settings_ai_server_line),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxWidth().settingsCard(colors).padding(HpSpace.L)) {
            SelectionContainer {
                BasicText(text = url, style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = colors.ink))
            }
            OutlinePill(
                label = stringResource(R.string.settings_ai_copy_url),
                icon = HpUiIcons.COPY,
                onClick = onCopy,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

/** **Quick setup**: the steps for the AI app picked. */
// Reason: FlowRow lets the pieces wrap at large text, and is still marked experimental.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SetupSection(url: String, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    var picked by rememberSaveable { mutableIntStateOf(0) }
    val guide = guides[picked]
    SettingsSection(
        title = stringResource(R.string.settings_ai_setup),
        description = stringResource(R.string.settings_ai_setup_line),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxWidth().settingsCard(colors).padding(HpSpace.L)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
                verticalArrangement = Arrangement.spacedBy(HpSpace.S),
            ) {
                guides.forEachIndexed { index, item ->
                    GuidePill(
                        label = stringResource(item.label),
                        isPicked = index == picked,
                        onPick = { picked = index },
                    )
                }
            }
            BasicText(
                text = stringResource(guide.summary),
                style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = colors.ink),
                modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
            )
            val step = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.45f)
            stringArrayResource(guide.steps).forEachIndexed { index, text ->
                Row(modifier = Modifier.padding(top = 6.dp).semantics(mergeDescendants = true) {}) {
                    BasicText(
                        text = stringResource(R.string.settings_ai_step, index + 1),
                        style = step.copy(fontWeight = FontWeight.Bold),
                    )
                    BasicText(
                        text = text.replace(oldValue = "{url}", newValue = url),
                        style = step,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun GuidePill(label: String, isPicked: Boolean, onPick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(20.dp)
    val edge = when {
        !isPicked -> colors.hairBorder
        colors.isGlass -> colors.raisedBorder
        else -> colors.reverse
    }
    Box(
        modifier = modifier
            .hpPress(onClick = onPick, pressedScale = 0.96f)
            .semantics { selected = isPicked }
            .background(color = if (isPicked) colors.reverse else colors.raised, shape = shape)
            .border(width = 1.dp, color = edge, shape = shape)
            .heightIn(min = PILL)
            .hpInsideEdge()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.Bold,
                color = if (isPicked) colors.reverseInk else colors.muted,
            ),
        )
    }
}
