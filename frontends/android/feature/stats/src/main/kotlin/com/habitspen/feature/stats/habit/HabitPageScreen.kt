package com.habitspen.feature.stats.habit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.core.ui.ToastWords
import com.habitspen.core.ui.refusalText
import com.habitspen.core.ui.saveFailedText
import com.habitspen.feature.stats.R

/** The page with its state holder: what happened is said once, as a toast. */
@Composable
internal fun HabitPageScreen(viewModel: HabitPageViewModel, actions: HabitPageActions, back: HabitBack) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Said((state as? HabitPageUiState.Shown)?.message, actions.say, viewModel::onEvent)
    HabitPageContent(state = state, onEvent = viewModel::onEvent, actions = actions, back = back)
}

@Composable
private fun Said(message: HabitMessage?, onToast: (ToastWords) -> Unit, onEvent: (HabitPageEvent) -> Unit) {
    if (message == null) return
    val words = messageText(message)
    val say by rememberUpdatedState(onToast)
    LaunchedEffect(message) {
        say(ToastWords(words))
        onEvent(HabitPageEvent.MessageShown)
    }
}

@Composable
private fun messageText(message: HabitMessage): String = when (message) {
    is HabitMessage.Restored -> stringResource(R.string.habit_restored, message.name)
    is HabitMessage.Refused -> refusalText(message.problem)
    is HabitMessage.NotSaved -> saveFailedText(message.isStorageFull)
    HabitMessage.NoteSaved -> stringResource(R.string.habit_note_saved)
    HabitMessage.NoteRemoved -> stringResource(R.string.habit_note_removed)
}
