package com.habitspen.feature.journal.writer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.designsystem.controls.HpTallSheet
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.ui.refusalText
import com.habitspen.feature.journal.R
import com.habitspen.feature.journal.sheets.SheetTitleRow

private const val PROMPTS_SHARE = 0.92f
private const val HINT_SP = 14f
internal const val PROMPTS_LAYER = "writer-prompts"

// 14, and the 4 that Flutter adds inside an outlined field.
private val FIELD_SIDES = 18.dp

/** *My prompts*, a sheet over the writer (J-06, `§8`); [sheet] is null while it is closed. */
@Composable
internal fun PromptsOverlay(sheet: PromptsSheet?, onEvent: (WriterEvent) -> Unit) {
    // What it showed stays on it while it slides away.
    var last by remember { mutableStateOf(sheet) }
    if (sheet != null) last = sheet
    HpSheet(
        visible = sheet != null,
        onDismiss = { onEvent(WriterEvent.ClosePrompts) },
        modifier = Modifier.testTag(PROMPTS_LAYER),
    ) {
        HpTallSheet(share = PROMPTS_SHARE) {
            last?.let { PromptsContent(sheet = it, onEvent = onEvent) }
        }
    }
}

@Composable
internal fun PromptsContent(sheet: PromptsSheet, onEvent: (WriterEvent) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val field = rememberTextFieldState()
    LaunchedEffect(sheet.added) {
        if (sheet.added > 0) field.clearText()
    }
    val add = { onEvent(WriterEvent.AddPrompt(field.text.toString())) }
    Column(modifier = modifier.fillMaxSize().padding(horizontal = HpSpace.TAB_PADDING)) {
        SheetTitleRow(
            title = stringResource(R.string.journal_my_prompts),
            modifier = Modifier.padding(top = 10.dp, bottom = 8.dp),
        ) {
            HpPillButton(
                label = stringResource(R.string.journal_done),
                onClick = { onEvent(WriterEvent.ClosePrompts) },
                reversed = true,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PromptField(field = field, onAdd = add, modifier = Modifier.weight(1f))
            HpPillButton(label = stringResource(R.string.journal_add), onClick = add, reversed = true)
        }
        sheet.problem?.let {
            BasicText(
                text = refusalText(it),
                modifier = Modifier.padding(top = 8.dp),
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.destructive),
            )
        }
        OwnPrompts(own = sheet.own, onDelete = { onEvent(WriterEvent.DeletePrompt(it.id)) })
    }
}

@Composable
private fun PromptField(field: TextFieldState, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val style = HpType.body(
        sizeSp = 15f,
        weight = FontWeight.Medium,
        color = colors.ink,
        letterSpacingSp = HpType.FIELD_SPACING,
        lineHeightMultiple = HpType.FIELD_LINE,
    )
    val hint = stringResource(R.string.journal_prompt_hint)
    BasicTextField(
        state = field,
        modifier = modifier
            .background(color = colors.card, shape = RoundedCornerShape(HpRadii.R16))
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = FIELD_SIDES, vertical = 12.dp),
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = style.forName(field.text.toString()),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done,
        ),
        onKeyboardAction = KeyboardActionHandler { onAdd() },
        cursorBrush = SolidColor(colors.accent),
        decorator = TextFieldDecorator { inner ->
            if (field.text.isEmpty()) {
                BasicText(
                    text = hint,
                    style = style.copy(color = colors.placeholder, fontSize = HpType.sp(HINT_SP)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            inner()
        },
    )
}

@Composable
private fun OwnPrompts(own: List<OwnPrompt>, onDelete: (OwnPrompt) -> Unit) {
    val colors = HpTheme.colors
    if (own.isEmpty()) {
        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            BasicText(
                text = stringResource(R.string.journal_prompts_empty),
                style = HpType.body(sizeSp = 14f, weight = FontWeight.Medium, color = colors.muted)
                    .copy(textAlign = TextAlign.Center),
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(own, key = { it.id.value }) { prompt -> OwnPromptRow(prompt = prompt, onDelete = { onDelete(prompt) }) }
    }
}

@Composable
private fun OwnPromptRow(prompt: OwnPrompt, onDelete: () -> Unit) {
    val colors = HpTheme.colors
    val delete = stringResource(R.string.journal_delete_prompt)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hpSurface(colors = colors, cornerRadius = HpRadii.R18, color = colors.card)
            .hpInsideEdge()
            .padding(start = 14.dp, top = 10.dp, end = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = prompt.text,
            modifier = Modifier.weight(1f),
            style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.ink).forName(prompt.text),
        )
        Box(
            modifier = Modifier
                .semantics { contentDescription = delete }
                .hpPress(onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(icon = HpHabitIcons.TRASH, size = 18.dp, tint = colors.destructive)
        }
    }
}
