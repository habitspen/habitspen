package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpShadows
import com.habitspen.core.designsystem.theme.hpTopHighlight

/**
 * Confirmation dialog card (`HpConfirmOverlay`, stage-b.md §5):
 * keeps focus trapped inside the dialog window and closes only this card on Back.
 */
@Composable
public fun HpConfirmCard(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    cancelLabel: String? = null,
    destructive: Boolean = false,
) {
    val colors = HpTheme.colors
    val resolvedCancel = cancelLabel ?: stringResource(R.string.ds_cancel)
    val shape = RoundedCornerShape(HpRadii.R24)
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Column(
            modifier = modifier
                .padding(HpSpace.L)
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .semantics { paneTitle = title }
                .hpShadows(shadows = colors.raisedShadows, shape = shape)
                .background(color = colors.sheetBackground, shape = shape)
                .border(width = 1.dp, color = colors.hairBorder, shape = shape)
                .hpTopHighlight(color = colors.hairTopHighlight, cornerRadius = HpRadii.R24)
                .padding(HpSpace.L),
            verticalArrangement = Arrangement.spacedBy(HpSpace.M),
        ) {
            BasicText(
                text = title,
                style = HpType.heading(sizeSp = 20f).copy(color = colors.ink),
            )
            BasicText(
                text = body,
                style = HpType.body().copy(color = colors.muted),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
            ) {
                HpPillButton(
                    label = resolvedCancel,
                    onClick = onCancel,
                    primary = false,
                    modifier = Modifier.weight(1f),
                )
                HpPillButton(
                    label = confirmLabel,
                    onClick = onConfirm,
                    primary = !destructive,
                    destructive = destructive,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Unsaved-changes confirmation card (`HpDiscardOverlay`, stage-b.md §5 & §5.1):
 * asks `"Discard unsaved changes?"` with **Keep editing** and **Discard**.
 */
@Composable
public fun HpDiscardCard(onKeepEditing: () -> Unit, onDiscard: () -> Unit, modifier: Modifier = Modifier) {
    HpConfirmCard(
        title = stringResource(R.string.ds_discard_title),
        body = stringResource(R.string.ds_discard_body),
        confirmLabel = stringResource(R.string.ds_discard),
        cancelLabel = stringResource(R.string.ds_keep_editing),
        onConfirm = onDiscard,
        onCancel = onKeepEditing,
        destructive = true,
        modifier = modifier,
    )
}
