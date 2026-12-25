package com.habitspen.feature.auth.reset

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.habitspen.feature.auth.R
import com.habitspen.feature.auth.parts.AuthField
import com.habitspen.feature.auth.parts.AuthMainButton
import com.habitspen.feature.auth.parts.AuthMessage
import com.habitspen.feature.auth.parts.AuthScaffold
import com.habitspen.feature.auth.parts.AuthSecondaryButton
import com.habitspen.feature.auth.parts.FieldSpec
import com.habitspen.feature.auth.parts.Trailing
import com.habitspen.feature.auth.parts.formatCountdown

/** **Forgot password?**: where the code is to be sent. */
@Composable
internal fun ForgotPasswordPage(state: ForgotUiState, onEvent: (ForgotEvent) -> Unit, onBack: () -> Unit) {
    AuthScaffold(onBack = onBack) {
        ResetHeading(
            title = stringResource(R.string.auth_forgot),
            line = AnnotatedString(stringResource(R.string.auth_forgot_line)),
        )
        Spacer(modifier = Modifier.height(28.dp))
        AuthField(
            value = state.email,
            onValueChange = { onEvent(ForgotEvent.Typed(it)) },
            spec = FieldSpec(
                label = stringResource(R.string.auth_field_email),
                hint = stringResource(R.string.auth_field_email_hint),
                keyboard = KeyboardType.Email,
                action = ImeAction.Done,
                contentType = ContentType.EmailAddress,
            ),
            invalid = state.mistake != null,
            onDone = { onEvent(ForgotEvent.Send) },
        )
        AuthMessage(text = mistakeText(state.mistake), isError = true)
        Spacer(modifier = Modifier.height(28.dp))
        val send = if (state.wait > 0) {
            stringResource(R.string.auth_try_again_in, formatCountdown(state.wait))
        } else {
            stringResource(R.string.auth_forgot_send)
        }
        AuthMainButton(
            spoken = send,
            onClick = { onEvent(ForgotEvent.Send) },
            enabled = state.wait == 0,
            trailing = if (state.isBusy) Trailing.SPINNER else Trailing.ARROW,
        )
        Spacer(modifier = Modifier.height(12.dp))
        AuthSecondaryButton(text = stringResource(R.string.auth_back_to_log_in), onClick = onBack)
    }
}
