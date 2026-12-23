package com.habitspen.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.habitspen.core.ui.refusalText
import com.habitspen.core.ui.saveFailedText
import com.habitspen.feature.today.navigation.TodayMessage

/** The toast for what Today did. */
@Composable
internal fun todayToastText(message: TodayMessage): String = when (message) {
    is TodayMessage.Cleared -> stringResource(R.string.app_toast_cleared_note, message.name)

    is TodayMessage.PerfectDay -> if (message.streak > 0) {
        pluralStringResource(id = R.plurals.app_toast_perfect_streak, count = message.streak, message.streak)
    } else {
        stringResource(R.string.app_toast_perfect)
    }

    is TodayMessage.Refused -> refusalText(message.problem)

    is TodayMessage.Failed -> saveFailedText(message.storageFull)
}
