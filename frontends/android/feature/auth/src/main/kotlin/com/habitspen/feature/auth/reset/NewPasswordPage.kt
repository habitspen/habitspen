package com.habitspen.feature.auth.reset

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.auth.R
import com.habitspen.feature.auth.parts.AuthMainButton
import com.habitspen.feature.auth.parts.AuthMessage
import com.habitspen.feature.auth.parts.AuthPasswordField
import com.habitspen.feature.auth.parts.AuthScaffold
import com.habitspen.feature.auth.parts.FieldSpec
import com.habitspen.feature.auth.parts.Trailing
import com.habitspen.feature.auth.parts.withStrong

/** **Choose a new password.**, and what it comes to. */
@Composable
internal fun NewPasswordPage(
    state: NewPasswordUiState,
    email: String,
    onEvent: (NewPasswordEvent) -> Unit,
    links: NewPasswordLinks,
) {
    when (state.step) {
        NewPasswordStep.FORM -> Form(state = state, email = email, onEvent = onEvent, onBack = links.onBack)
        NewPasswordStep.DONE -> Changed(onLogIn = links.onLogIn)
        NewPasswordStep.EXPIRED -> RanOut(onBack = links.onBack)
    }
}

@Composable
private fun Form(state: NewPasswordUiState, email: String, onEvent: (NewPasswordEvent) -> Unit, onBack: () -> Unit) {
    AuthScaffold(onBack = onBack) {
        ResetHeading(
            title = stringResource(R.string.auth_new_title),
            line = withStrong(
                body = stringResource(R.string.auth_new_for, email),
                part = email,
                ink = HpTheme.colors.ink,
            ),
            sizeSp = 38f,
        )
        Spacer(modifier = Modifier.height(24.dp))
        AuthPasswordField(
            value = state.password,
            onValueChange = { onEvent(NewPasswordEvent.Typed(it)) },
            spec = newPasswordSpec(stringResource(R.string.auth_new_password), ImeAction.Next),
            invalid = state.mistake != null,
        )
        Spacer(modifier = Modifier.height(10.dp))
        AuthPasswordField(
            value = state.repeat,
            onValueChange = { onEvent(NewPasswordEvent.TypedRepeat(it)) },
            spec = newPasswordSpec(stringResource(R.string.auth_new_repeat), ImeAction.Done),
            invalid = state.mistake != null,
            onDone = { onEvent(NewPasswordEvent.Submit) },
        )
        Spacer(modifier = Modifier.height(10.dp))
        LengthHelp()
        AuthMessage(text = mistakeText(state.mistake), isError = true)
        Spacer(modifier = Modifier.height(26.dp))
        AuthMainButton(
            spoken = stringResource(R.string.auth_new_set),
            onClick = { onEvent(NewPasswordEvent.Submit) },
            trailing = if (state.isBusy) Trailing.SPINNER else Trailing.ARROW,
        )
    }
}

@Composable
private fun newPasswordSpec(label: String, action: ImeAction): FieldSpec = FieldSpec(
    label = label,
    hint = stringResource(R.string.auth_field_password_hint),
    action = action,
    contentType = ContentType.NewPassword,
)

@Composable
private fun LengthHelp() {
    val colors = HpTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        HpIcon(HpUiIcons.INFO, size = 15.dp, tint = colors.accent)
        Spacer(modifier = Modifier.width(6.dp))
        BasicText(
            text = stringResource(R.string.auth_new_help),
            style = HpType.body(sizeSp = 14f, weight = FontWeight.Medium, color = colors.muted),
        )
    }
}

@Composable
private fun Changed(onLogIn: () -> Unit) {
    // There is nothing to go back to: the code is used up.
    BackHandler { onLogIn() }
    AuthScaffold(onBack = null) {
        ResetHeading(
            title = stringResource(R.string.auth_changed_title),
            line = AnnotatedString(stringResource(R.string.auth_changed_line)),
        )
        Spacer(modifier = Modifier.height(32.dp))
        AuthMainButton(spoken = stringResource(R.string.auth_log_in), onClick = onLogIn)
    }
}

@Composable
private fun RanOut(onBack: () -> Unit) {
    AuthScaffold(onBack = onBack) {
        ResetHeading(
            title = stringResource(R.string.auth_expired_title),
            line = AnnotatedString(stringResource(R.string.auth_expired_line)),
        )
        Spacer(modifier = Modifier.height(32.dp))
        AuthMainButton(spoken = stringResource(R.string.auth_expired_new), onClick = onBack)
    }
}
