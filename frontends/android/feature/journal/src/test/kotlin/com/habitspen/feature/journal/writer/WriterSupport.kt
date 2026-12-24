package com.habitspen.feature.journal.writer

import androidx.lifecycle.SavedStateHandle
import com.habitspen.feature.journal.Journaling
import com.habitspen.feature.journal.navigation.JournalWriterKey
import kotlin.random.Random

/** The writer on this store, collecting. */
internal fun Journaling.writer(
    key: JournalWriterKey = JournalWriterKey(),
    saved: SavedStateHandle = SavedStateHandle(),
): WriterViewModel {
    val model = WriterViewModel(store = store, clock = clock, key = key, saved = saved, random = Random(1))
    collect(model.state)
    return model
}

internal fun Journaling.send(model: WriterViewModel, vararg events: WriterEvent) {
    for (event in events) {
        model.onEvent(event)
        settle()
    }
}

internal val WriterViewModel.shown: WriterUiState get() = state.value

internal fun WriterViewModel.said(): WriterNotice? = shown.notice?.notice
