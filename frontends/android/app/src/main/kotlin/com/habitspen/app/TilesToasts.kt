package com.habitspen.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.habitspen.core.ui.refusalText
import com.habitspen.core.ui.saveFailedText
import com.habitspen.feature.tiles.navigation.TilesMessage

/** The toast for what the Tiles tab did. */
@Composable
internal fun tilesToastText(message: TilesMessage): String = when (message) {
    is TilesMessage.Moved -> movedText(message)
    is TilesMessage.Restored -> stringResource(R.string.app_toast_restored, message.name)
    is TilesMessage.GroupDeleted -> stringResource(R.string.app_toast_group_deleted, message.name)
    is TilesMessage.Cleared -> stringResource(R.string.app_toast_cleared, message.name)
    is TilesMessage.Refused -> refusalText(message.problem)
    is TilesMessage.Failed -> saveFailedText(message.storageFull)
}

@Composable
private fun movedText(message: TilesMessage.Moved): String {
    val group = message.group
    return if (group == null) {
        pluralStringResource(id = R.plurals.app_toast_moved_out, count = message.count, message.count)
    } else {
        pluralStringResource(id = R.plurals.app_toast_moved_to, count = message.count, message.count, group)
    }
}
