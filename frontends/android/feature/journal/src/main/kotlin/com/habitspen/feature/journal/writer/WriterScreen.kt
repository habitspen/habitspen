package com.habitspen.feature.journal.writer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.core.designsystem.controls.HpDiscardCard
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.designsystem.controls.HpTallSheet
import com.habitspen.core.designsystem.controls.hpSheetListEnd
import com.habitspen.core.domain.journal.richTextOf
import com.habitspen.core.domain.journal.toMarkdown
import com.habitspen.core.ui.GuardSheet
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.journal.R
import com.habitspen.feature.journal.sheets.DayPickerContent
import com.habitspen.feature.journal.sheets.TALL_SHEET

/** The writer on the back stack: says what it has to say and leaves when it is done. */
@Composable
internal fun WriterScreen(model: WriterViewModel, onToast: (ToastWords) -> Unit, onDone: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val noticed = state.notice
    if (noticed != null) {
        val words = writerWords(noticed.notice)
        LaunchedEffect(noticed.id) {
            onToast(words)
            model.onEvent(WriterEvent.NoticeShown(noticed.id))
        }
    }
    if (state.isDone) {
        LaunchedEffect(Unit) { onDone() }
    }
    WriterContent(state = state, onEvent = model::onEvent)
}

/** The writer's sheet: its header, the page, the open panel and the toolbar (`§7`). */
@Composable
internal fun WriterContent(state: WriterUiState, onEvent: (WriterEvent) -> Unit, modifier: Modifier = Modifier) {
    GuardSheet(
        canClose = !state.isDirty && state.panel == WriterPanel.NONE && !state.asksToDiscard,
        onCloseBlocked = { onEvent(WriterEvent.Back) },
    )
    HpTallSheet(share = TALL_SHEET, modifier = modifier) {
        if (state.isReady) Writing(state = state, onEvent = onEvent)
    }
    if (state.asksToDiscard) {
        HpDiscardCard(
            body = stringResource(R.string.journal_discard_entry),
            onKeepEditing = { onEvent(WriterEvent.KeepEditing) },
            onDiscard = { onEvent(WriterEvent.Discard) },
        )
    }
}

@Composable
private fun Writing(state: WriterUiState, onEvent: (WriterEvent) -> Unit) {
    val body = rememberBody(state.body, onEvent)
    val focus = remember { FocusRequester() }
    var picksDay by rememberSaveable { mutableStateOf(false) }
    // The page keeps clear of the system's buttons itself, so the sheets over it reach the edge.
    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight().hpSheetListEnd()) {
        WriterHeader(state = state, onEvent = onEvent)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, top = 14.dp, end = 20.dp, bottom = 20.dp),
        ) {
            if (state.source.isNotEmpty()) WriterSource(state.source)
            DateRow(state = state, onClick = { onEvent(WriterEvent.Toggle(WriterPanel.DATE)) })
            TitleField(title = state.title, onTitle = { onEvent(WriterEvent.Title(it)) })
            if (state.prompt.isNotEmpty()) {
                ChosenPrompt(prompt = state.prompt, onRemove = { onEvent(WriterEvent.RemovePrompt) })
            }
            BodyField(field = body.field, focus = focus, onValue = body::change, onNewLine = body::newLine)
            Attached(state = state, onEvent = onEvent)
        }
        PanelReveal(
            state = state,
            onEvent = onEvent,
            onHash = {
                onEvent(WriterEvent.ClosePanel)
                body.hash()
                focus.requestFocus()
            },
            onPickDate = { picksDay = true },
        )
        Toolbar(
            field = body.field,
            state = state,
            onMark = {
                body.toggle(it)
                focus.requestFocus()
            },
            onMore = { onEvent(WriterEvent.Toggle(WriterPanel.MORE)) },
        )
    }
    HpSheet(visible = picksDay, onDismiss = { picksDay = false }) {
        DayPickerContent(
            selected = state.day,
            today = state.today,
            onPick = {
                picksDay = false
                onEvent(WriterEvent.PickDay(it))
            },
        )
    }
    PromptsOverlay(sheet = state.promptsSheet, onEvent = onEvent)
}

/**
 * The field's own hold on the text: typing is applied at once, and the ViewModel is told the stored
 * form. A turned phone makes it again from what the ViewModel holds, cursor kept.
 */
@Composable
private fun rememberBody(markdown: String, onEvent: (WriterEvent) -> Unit): BodyHolder {
    var start by rememberSaveable { mutableIntStateOf(-1) }
    var end by rememberSaveable { mutableIntStateOf(-1) }
    val holder = remember {
        val rich = richTextOf(markdown)
        val length = rich.text.length
        val selection = if (start < 0) {
            TextRange(length)
        } else {
            TextRange(start = start.coerceAtMost(length), end = end.coerceAtMost(length))
        }
        BodyHolder(RichField(rich, selection))
    }
    holder.onChange = { before, after ->
        start = after.selection.start
        end = after.selection.end
        if (before.rich != after.rich) onEvent(WriterEvent.Body(after.rich.toMarkdown()))
    }
    return holder
}
