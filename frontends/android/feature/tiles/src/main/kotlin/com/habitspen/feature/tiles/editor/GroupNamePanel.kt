package com.habitspen.feature.tiles.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.Group
import com.habitspen.feature.tiles.R

/**
 * Asks for a new Group's name, over the editor (G21). [onCreate] gets the trimmed name; the Group
 * itself is made on Save.
 */
@Composable
internal fun GroupNamePanel(groups: List<Group>, onCreate: (String) -> Unit, onCancel: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler(onBack = onCancel)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Scrim(onClick = onCancel)
        GroupForm(
            labels = GroupFormLabels(
                title = stringResource(R.string.tiles_group_new_title),
                save = stringResource(R.string.tiles_group_create),
            ),
            groups = groups,
            onSave = onCreate,
            onCancel = onCancel,
            modifier = Modifier
                .background(
                    color = HpTheme.colors.sheetBackground,
                    shape = RoundedCornerShape(topStart = HpRadii.R28, topEnd = HpRadii.R28),
                )
                .pointerInput(Unit) { detectTapGestures {} },
            nameModifier = Modifier.focusRequester(focus),
        )
    }
}

/** Dims the editor behind the panel; a tap on it cancels. */
@Composable
private fun Scrim(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HpTheme.colors.scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    )
}
