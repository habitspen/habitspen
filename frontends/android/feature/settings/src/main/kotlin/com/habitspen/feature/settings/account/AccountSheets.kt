package com.habitspen.feature.settings.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.FieldKeys
import com.habitspen.feature.settings.page.PasswordField
import com.habitspen.feature.settings.page.SheetButton
import com.habitspen.feature.settings.page.SheetColumn
import com.habitspen.feature.settings.page.SheetError
import com.habitspen.feature.settings.page.SheetField
import com.habitspen.feature.settings.page.SheetText
import com.habitspen.feature.settings.page.SheetTitle
import com.habitspen.feature.settings.page.SheetWayOut
import com.habitspen.feature.settings.page.emphasised

/** What one of the three sheets holds. */
@Composable
internal fun AccountFormContent(
    form: AccountForm,
    onEvent: (AccountSheetEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (form) {
        is AccountForm.Email -> EmailForm(form = form, onEvent = onEvent, modifier = modifier)
        is AccountForm.Password -> PasswordForm(form = form, onEvent = onEvent, modifier = modifier)
        is AccountForm.Delete -> DeleteForm(form = form, onEvent = onEvent, modifier = modifier)
    }
}

private fun typed(field: AccountField, onEvent: (AccountSheetEvent) -> Unit): (String) -> Unit =
    { onEvent(AccountSheetEvent.Typed(field, it)) }

private fun left(field: AccountField, onEvent: (AccountSheetEvent) -> Unit): () -> Unit =
    { onEvent(AccountSheetEvent.Left(field)) }

@Composable
private fun EmailForm(form: AccountForm.Email, onEvent: (AccountSheetEvent) -> Unit, modifier: Modifier = Modifier) {
    SheetColumn(modifier = modifier) {
        val sentTo = form.sentTo
        if (sentTo != null) {
            LinkSent(current = form.current, sentTo = sentTo, onDone = { onEvent(AccountSheetEvent.Close) })
            return@SheetColumn
        }
        SheetTitle(stringResource(R.string.settings_change_email))
        SheetText(AnnotatedString(stringResource(R.string.settings_email_line)), Modifier.padding(top = 10.dp))
        val isWrong = form.isEmailWrong
        SheetField(
            value = form.email,
            onValueChange = typed(AccountField.EMAIL, onEvent),
            label = stringResource(R.string.settings_new_email),
            hint = stringResource(R.string.settings_email_hint),
            isInvalid = isWrong,
            keys = FieldKeys(keyboard = KeyboardType.Email),
            onLeave = left(AccountField.EMAIL, onEvent),
            modifier = Modifier.padding(top = 16.dp),
        )
        PasswordField(
            value = form.password,
            onValueChange = typed(AccountField.PASSWORD, onEvent),
            label = stringResource(R.string.settings_password_field),
            keys = FieldKeys(action = ImeAction.Done, onDone = { onEvent(AccountSheetEvent.Submit) }),
            modifier = Modifier.padding(top = 12.dp),
        )
        val problem = if (isWrong) stringResource(R.string.settings_email_wrong) else form.problem
        if (problem != null) SheetError(problem, Modifier.padding(top = 12.dp))
        SheetButton(
            label = stringResource(if (form.isBusy) R.string.settings_sending else R.string.settings_send_link),
            isEnabled = form.canSubmit,
            onClick = { onEvent(AccountSheetEvent.Submit) },
            modifier = Modifier.padding(top = 18.dp),
        )
        SheetWayOut(
            label = stringResource(R.string.settings_cancel),
            onClick = { onEvent(AccountSheetEvent.Close) },
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun LinkSent(current: String, sentTo: String, onDone: () -> Unit) {
    val colors = HpTheme.colors
    SheetTitle(stringResource(R.string.settings_check_inbox))
    Spacer(Modifier.height(16.dp))
    Box(modifier = Modifier.padding(bottom = 14.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier.size(64.dp).background(colors.reverse, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(icon = HpHabitIcons.MAIL, size = 28.dp, tint = colors.accent)
        }
    }
    SheetText(
        text = emphasised(stringResource(R.string.settings_link_sent, sentTo, current), sentTo),
        isCentred = true,
    )
    SheetButton(
        label = stringResource(R.string.settings_done),
        onClick = onDone,
        modifier = Modifier.padding(top = 20.dp),
    )
}

@Composable
private fun PasswordForm(
    form: AccountForm.Password,
    onEvent: (AccountSheetEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    SheetColumn(modifier = modifier) {
        SheetTitle(stringResource(R.string.settings_change_password))
        SheetText(AnnotatedString(stringResource(R.string.settings_new_password_note)), Modifier.padding(top = 8.dp))
        PasswordField(
            value = form.current,
            onValueChange = typed(AccountField.PASSWORD, onEvent),
            label = stringResource(R.string.settings_current_password),
            modifier = Modifier.padding(top = 16.dp),
        )
        PasswordField(
            value = form.new,
            onValueChange = typed(AccountField.NEW_PASSWORD, onEvent),
            label = stringResource(R.string.settings_new_password),
            onLeave = left(AccountField.NEW_PASSWORD, onEvent),
            modifier = Modifier.padding(top = 12.dp),
        )
        BasicText(
            text = stringResource(R.string.settings_password_help),
            style = HpType.body(sizeSp = 14f, color = HpTheme.colors.muted),
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp),
        )
        PasswordField(
            value = form.repeated,
            onValueChange = typed(AccountField.REPEATED_PASSWORD, onEvent),
            label = stringResource(R.string.settings_repeat_password),
            keys = FieldKeys(action = ImeAction.Done, onDone = { onEvent(AccountSheetEvent.Submit) }),
            onLeave = left(AccountField.REPEATED_PASSWORD, onEvent),
            modifier = Modifier.padding(top = 12.dp),
        )
        val problem = form.typedProblem?.let { passwordProblemText(it) } ?: form.problem
        if (problem != null) SheetError(problem, Modifier.padding(top = 12.dp))
        SheetButton(
            label = stringResource(
                if (form.isBusy) R.string.settings_changing else R.string.settings_change_password,
            ),
            isEnabled = form.canSubmit,
            onClick = { onEvent(AccountSheetEvent.Submit) },
            modifier = Modifier.padding(top = 18.dp),
        )
        SheetWayOut(
            label = stringResource(R.string.settings_cancel),
            onClick = { onEvent(AccountSheetEvent.Close) },
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun passwordProblemText(problem: PasswordProblem): String = stringResource(
    when (problem) {
        PasswordProblem.TOO_SHORT -> R.string.settings_password_short
        PasswordProblem.MISMATCH -> R.string.settings_password_mismatch
    },
)

@Composable
private fun DeleteForm(form: AccountForm.Delete, onEvent: (AccountSheetEvent) -> Unit, modifier: Modifier = Modifier) {
    SheetColumn(modifier = modifier) {
        SheetTitle(stringResource(R.string.settings_delete_account_title))
        SheetText(AnnotatedString(stringResource(R.string.settings_delete_account_body)), Modifier.padding(top = 8.dp))
        PasswordField(
            value = form.password,
            onValueChange = typed(AccountField.PASSWORD, onEvent),
            label = stringResource(R.string.settings_delete_password),
            keys = FieldKeys(action = ImeAction.Done, onDone = { onEvent(AccountSheetEvent.Submit) }),
            modifier = Modifier.padding(top = 16.dp),
        )
        val problem = form.problem
        if (problem != null) SheetError(problem, Modifier.padding(top = 12.dp))
        SheetButton(
            label = stringResource(if (form.isBusy) R.string.settings_deleting else R.string.settings_delete_mine),
            isEnabled = form.canSubmit,
            isDestructive = true,
            onClick = { onEvent(AccountSheetEvent.Submit) },
            modifier = Modifier.padding(top = 18.dp),
        )
        SheetWayOut(
            label = stringResource(R.string.settings_keep_account),
            onClick = { onEvent(AccountSheetEvent.Close) },
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
