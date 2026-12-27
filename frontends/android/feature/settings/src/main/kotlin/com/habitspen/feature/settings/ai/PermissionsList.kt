package com.habitspen.feature.settings.ai

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.data.AiRight
import com.habitspen.core.designsystem.controls.HpSwitch
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.feature.settings.R

private class RightWords(
    val right: AiRight,
    @StringRes val label: Int,
    @StringRes val caption: Int? = null,
)

private val words = listOf(
    RightWords(right = AiRight.LOG_HABITS, label = R.string.settings_ai_log),
    RightWords(
        right = AiRight.WRITE_HABITS,
        label = R.string.settings_ai_write,
        caption = R.string.settings_ai_write_line,
    ),
    RightWords(
        right = AiRight.READ_JOURNAL,
        label = R.string.settings_ai_read_journal,
        caption = R.string.settings_ai_off_at_first,
    ),
    RightWords(
        right = AiRight.WRITE_JOURNAL,
        label = R.string.settings_ai_write_journal,
        caption = R.string.settings_ai_write_journal_line,
    ),
    RightWords(
        right = AiRight.ARCHIVE_HABITS,
        label = R.string.settings_ai_archive,
        caption = R.string.settings_ai_off_at_first,
    ),
)

/** What a connection may do: reading always, each other thing with its switch, deleting never. */
@Composable
internal fun PermissionsList(rights: Set<AiRight>, onTurn: (AiRight, Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val label = HpType.body(sizeSp = 15f, weight = FontWeight.SemiBold, color = colors.ink)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicText(
                text = stringResource(R.string.settings_ai_read),
                style = label,
                modifier = Modifier.weight(1f),
            )
            Chip(text = stringResource(R.string.settings_ai_always), isStrong = true)
        }
        words.forEach { row ->
            val name = stringResource(row.label)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(text = name, style = label)
                    if (row.caption != null) {
                        BasicText(
                            text = stringResource(row.caption),
                            style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.35f),
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                HpSwitch(
                    checked = row.right in rights,
                    onCheckedChange = { onTurn(row.right, it) },
                    contentDescription = name,
                )
            }
        }
        BasicText(
            text = stringResource(R.string.settings_ai_never_delete),
            style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.muted),
        )
    }
}

/** A small word in a rounded box. [isStrong] writes it bold in the accent colour. */
@Composable
internal fun Chip(text: String, modifier: Modifier = Modifier, isStrong: Boolean = false) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .background(color = colors.raised, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .hpInsideEdge()
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        BasicText(
            text = text,
            style = HpType.body(
                sizeSp = 14f,
                weight = if (isStrong) FontWeight.Bold else FontWeight.SemiBold,
                color = if (isStrong) colors.accentText else colors.muted,
            ),
        )
    }
}
