package com.habitspen.feature.tiles.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.habitspen.core.designsystem.controls.HpEditorHeader
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType

/** How much of the screen an editor's sheet takes (`tall` in `showHpBottomSheet`). */
// Of the room under the grab bar: with it, the sheet is 92% of the screen, as today.
private const val TALL_SHEET = 0.915f

/**
 * The frame both editors share: Cancel · title · Add or Save, then the scrolling form. [overlay]
 * draws over the whole sheet.
 */
// Reason: the header's words and actions, the form and its overlay are one frame.
@Suppress("LongParameterList")
@Composable
internal fun EditorSheet(
    title: String,
    saveLabel: String,
    canSave: Boolean,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    overlay: @Composable () -> Unit = {},
    form: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxWidth().fillMaxHeight(TALL_SHEET)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HpEditorHeader(
                title = title,
                saveLabel = saveLabel,
                saveEnabled = canSave,
                onSave = onSave,
                onCancel = onCancel,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = HpSpace.PAGE_PADDING,
                        top = HpSpace.L,
                        end = HpSpace.PAGE_PADDING,
                        bottom = HpSpace.XXL,
                    ),
                verticalArrangement = Arrangement.spacedBy(HpSpace.XL),
                content = form,
            )
        }
        overlay()
    }
}

/** A refusal or a failed save, above the fields, read out when it appears. */
@Composable
internal fun EditorError(text: String, modifier: Modifier = Modifier) {
    BasicText(
        text = text,
        style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = HpTheme.colors.destructive),
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}
