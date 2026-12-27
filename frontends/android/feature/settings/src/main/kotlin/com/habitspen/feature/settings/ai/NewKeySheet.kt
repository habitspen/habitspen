package com.habitspen.feature.settings.ai

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpCircleButton
import com.habitspen.core.designsystem.controls.HpTallSheet
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.FieldKeys
import com.habitspen.feature.settings.page.OutlinePill
import com.habitspen.feature.settings.page.SheetButton
import com.habitspen.feature.settings.page.SheetError
import com.habitspen.feature.settings.page.SheetField
import com.habitspen.feature.settings.page.SheetText
import com.habitspen.feature.settings.page.nameLimit
import com.habitspen.feature.settings.page.settingsCard

private const val TALL = 0.92f

/** As long as the server takes. */
private const val NAME_LENGTH = 60

/** **New access key**, then **Save your access key** (ST-07). */
@Composable
internal fun NewKeySheet(
    form: NewKeyForm,
    onEvent: (NewKeyEvent) -> Unit,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    HpTallSheet(share = TALL, modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            Header(form = form, onClose = { onEvent(NewKeyEvent.Close) })
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, top = 6.dp, end = 20.dp, bottom = 24.dp),
            ) {
                val made = form.made
                if (made == null) {
                    Form(form = form, onEvent = onEvent)
                } else {
                    Secret(made = made, onCopy = onCopy, onDone = { onEvent(NewKeyEvent.Close) })
                }
            }
        }
    }
}

@Composable
private fun Header(form: NewKeyForm, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 20.dp, top = 14.dp, end = 16.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val title = if (form.made == null) R.string.settings_ai_new_key else R.string.settings_ai_save_key
        BasicText(
            text = stringResource(title),
            style = HpType.display(sizeSp = 26f, color = HpTheme.colors.ink, letterSpacingSp = -0.6f),
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        HpCircleButton(
            icon = HpUiIcons.CLOSE,
            iconSize = 18.dp,
            contentDescription = stringResource(R.string.settings_close),
            onClick = onClose,
            enabled = !form.isBusy,
        )
    }
}

@Composable
private fun Form(form: NewKeyForm, onEvent: (NewKeyEvent) -> Unit) {
    val focus = LocalFocusManager.current
    SheetField(
        value = form.name,
        onValueChange = { onEvent(NewKeyEvent.Named(it)) },
        label = stringResource(R.string.settings_ai_key_name),
        hint = stringResource(R.string.settings_ai_key_hint),
        keys = FieldKeys(action = ImeAction.Done, onDone = { focus.clearFocus() }),
        limit = nameLimit(NAME_LENGTH),
    )
    PermissionsList(
        rights = form.rights,
        onTurn = { right, on -> onEvent(NewKeyEvent.Turn(right, on)) },
        modifier = Modifier.padding(top = 12.dp).settingsCard(HpTheme.colors).padding(16.dp),
    )
    val problem = form.problem
    if (problem != null) SheetError(problem, Modifier.padding(top = 12.dp))
    SheetButton(
        label = stringResource(if (form.isBusy) R.string.settings_ai_creating else R.string.settings_ai_create),
        onClick = { onEvent(NewKeyEvent.Create) },
        isEnabled = form.canCreate,
        modifier = Modifier.padding(top = 16.dp),
    )
}

@Composable
private fun Secret(made: MadeKey, onCopy: (String) -> Unit, onDone: () -> Unit) {
    val colors = HpTheme.colors
    SheetText(AnnotatedString(stringResource(R.string.settings_ai_key_made, made.connection.name)))
    SelectionContainer(
        modifier = Modifier.padding(top = 14.dp).fillMaxWidth().settingsCard(colors).padding(16.dp),
    ) {
        BasicText(
            text = made.secret,
            style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = colors.ink),
        )
    }
    OutlinePill(
        label = stringResource(R.string.settings_ai_copy_key),
        icon = HpUiIcons.COPY,
        onClick = { onCopy(made.secret) },
        modifier = Modifier.padding(top = 14.dp),
    )
    SheetButton(
        label = stringResource(R.string.settings_ai_done),
        onClick = onDone,
        modifier = Modifier.padding(top = 14.dp),
    )
}
