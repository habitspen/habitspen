package com.habitspen.feature.settings.privacy

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.feature.settings.R

private const val TWO_LINES = 2

/** The sign of each kind of event; a kind this app doesn't know gets a plain one. */
private val signs: Map<String, HpIconName> = mapOf(
    "sign_in" to HpUiIcons.SIGNIN,
    "sign_in_failed" to HpUiIcons.SHIELD_ALERT,
    "password_changed" to HpUiIcons.KEY,
    "reset_requested" to HpUiIcons.KEY,
    "email_change_requested" to HpHabitIcons.MAIL,
    "email_changed" to HpHabitIcons.MAIL,
    "signed_out" to HpUiIcons.SIGNOUT,
    "signed_out_others" to HpUiIcons.SIGNOUT,
    "signed_out_everywhere" to HpUiIcons.SIGNOUT,
    "export" to HpUiIcons.DOWNLOAD,
    "deletion_requested" to HpHabitIcons.TRASH,
    "mcp_connected" to HpUiIcons.AI,
    "mcp_key_created" to HpUiIcons.KEY,
    "mcp_permissions_changed" to HpUiIcons.SETTINGS,
    "mcp_revoked" to HpUiIcons.SHIELD_ALERT,
)

/** Drawn in red: someone else may be trying to get in, or the account was asked to be deleted. */
private val alarming = setOf("sign_in_failed", "deletion_requested")

/** One event: its sign, what happened, and when and from where. */
@Composable
internal fun ActivityRow(row: EventRow, signFill: Color, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val isAlarming = row.kind in alarming
    val thisOne = stringResource(R.string.settings_device_this)
    Row(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RowSign(
            icon = signs[row.kind] ?: HpUiIcons.HISTORY,
            fill = if (isAlarming) colors.coralBackground else signFill,
            tint = if (isAlarming) colors.destructive else colors.ink,
            isEdged = !isAlarming,
        )
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp, top = 1.dp)) {
            BasicText(
                text = buildAnnotatedString {
                    append(row.title)
                    if (row.isThisOne) {
                        withStyle(SpanStyle(color = colors.accentText)) { append(thisOne) }
                    }
                },
                style = HpType.body(
                    sizeSp = 15f,
                    weight = FontWeight.SemiBold,
                    color = colors.ink,
                    lineHeightMultiple = 1.35f,
                ),
                maxLines = TWO_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = row.line,
                style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.35f).forName(row.line),
                maxLines = TWO_LINES,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}
