package com.habitspen.feature.journal.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpColorSwatches
import com.habitspen.core.designsystem.controls.HpConfirmCard
import com.habitspen.core.designsystem.controls.HpDiscardCard
import com.habitspen.core.designsystem.controls.HpEditorHeader
import com.habitspen.core.designsystem.controls.HpFormSection
import com.habitspen.core.designsystem.controls.HpNameInput
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.controls.paletteName
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.domain.limits.MAX_JOURNAL_NAME
import com.habitspen.core.model.codePointLength
import com.habitspen.core.ui.refusalText
import com.habitspen.feature.journal.R
import com.habitspen.feature.journal.tab.EditorQuestion
import com.habitspen.feature.journal.tab.JournalEditorState
import com.habitspen.feature.journal.tab.JournalEvent

private const val DELETE_EDGE = 0.35f

/** A new journal, or one's name and colour, and **Delete journal** for all but the main one. */
@Composable
internal fun JournalEditorContent(
    editor: JournalEditorState,
    onEvent: (JournalEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Laid out by hand, as today's app does it: everything, the header too, stands 18 in.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = HpSpace.TAB_PADDING, top = 10.dp, end = HpSpace.TAB_PADDING, bottom = HpSpace.XL),
    ) {
        val isNew = editor.id == null
        HpEditorHeader(
            title = stringResource(if (isNew) R.string.journal_new_journal else R.string.journal_edit_journal),
            saveLabel = stringResource(if (isNew) R.string.journal_add else R.string.journal_save),
            saveEnabled = editor.canSave,
            onSave = { onEvent(JournalEvent.EditorSave) },
            onCancel = { onEvent(JournalEvent.EditorClose) },
        )
        Spacer(Modifier.height(HpSpace.M))
        val problem = editor.problem
        if (problem != null) {
            ProblemBox(refusalText(problem))
            Spacer(Modifier.height(HpSpace.M))
        }
        NameAndColour(editor = editor, onEvent = onEvent)
        if (editor.isMain || !isNew) Spacer(Modifier.height(20.dp))
        if (editor.isMain) {
            MainNote()
        } else if (!isNew) {
            DeleteButton(onClick = { onEvent(JournalEvent.EditorAskDelete) })
        }
    }
    Question(editor = editor, onEvent = onEvent)
}

@Composable
private fun NameAndColour(editor: JournalEditorState, onEvent: (JournalEvent) -> Unit) {
    HpFormSection(
        title = stringResource(R.string.journal_name),
        trailing = stringResource(R.string.journal_counter, editor.name.codePointLength(), MAX_JOURNAL_NAME),
        trailingMuted = true,
        titleGap = HpSpace.S,
    ) {
        HpNameInput(
            value = editor.name,
            onValueChange = { onEvent(JournalEvent.EditorName(it)) },
            softMax = MAX_JOURNAL_NAME,
            hardMax = MAX_JOURNAL_NAME,
            placeholder = stringResource(R.string.journal_name_hint),
            large = true,
            onImeAction = { onEvent(JournalEvent.EditorSave) },
        )
    }
    Spacer(Modifier.height(HpSpace.L))
    HpFormSection(
        title = stringResource(R.string.journal_color),
        trailing = paletteName(editor.color),
        titleGap = 10.dp,
    ) {
        HpColorSwatches(selected = editor.color, onSelect = { onEvent(JournalEvent.EditorColor(it)) })
    }
}

@Composable
private fun ProblemBox(text: String) {
    BasicText(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .background(color = HpTheme.colors.coralBackground, shape = RoundedCornerShape(HpRadii.R14))
            .padding(HpSpace.M),
        style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = HpTheme.colors.destructive),
    )
}

@Composable
private fun MainNote() {
    val colors = HpTheme.colors
    BasicText(
        text = stringResource(R.string.journal_main_note),
        modifier = Modifier
            .fillMaxWidth()
            .hpSurface(colors = colors, cornerRadius = HpRadii.R18, color = colors.card)
            .hpInsideEdge()
            .padding(14.dp),
        style = HpType.body(
            sizeSp = 14f,
            weight = FontWeight.Medium,
            color = colors.muted,
            lineHeightMultiple = 1.4f,
        ),
    )
}

@Composable
private fun DeleteButton(onClick: () -> Unit) {
    val colors = HpTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hpPress(onClick = onClick, pressedScale = 0.97f)
            .background(color = colors.surface, shape = CircleShape)
            .border(width = 1.5.dp, color = colors.destructive.copy(alpha = DELETE_EDGE), shape = CircleShape)
            .defaultMinSize(minHeight = 48.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HpIcon(icon = HpHabitIcons.TRASH, size = 18.dp, tint = colors.destructive)
        Spacer(Modifier.width(HpSpace.S))
        Box {
            BasicText(
                text = stringResource(R.string.journal_delete_journal),
                style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = colors.destructive),
            )
        }
    }
}

/** The card over the editor: delete the journal, or drop what was typed. */
@Composable
private fun Question(editor: JournalEditorState, onEvent: (JournalEvent) -> Unit) {
    val keep = { onEvent(JournalEvent.EditorKeep) }
    when (editor.question) {
        EditorQuestion.DELETE -> HpConfirmCard(
            title = pluralStringResource(
                id = R.plurals.journal_delete_title,
                count = editor.entries,
                editor.name,
                editor.entries,
            ),
            body = stringResource(R.string.journal_delete_body),
            confirmLabel = stringResource(R.string.journal_delete),
            cancelLabel = stringResource(R.string.journal_keep),
            onConfirm = { onEvent(JournalEvent.EditorDelete) },
            onCancel = keep,
        )

        EditorQuestion.DISCARD -> HpDiscardCard(
            body = stringResource(R.string.journal_discard_body),
            onKeepEditing = keep,
            onDiscard = { onEvent(JournalEvent.EditorDiscard) },
        )

        null -> Unit
    }
}
