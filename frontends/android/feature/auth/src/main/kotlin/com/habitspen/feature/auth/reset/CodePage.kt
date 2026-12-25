package com.habitspen.feature.auth.reset

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.auth.R
import com.habitspen.feature.auth.parts.AuthInlineAction
import com.habitspen.feature.auth.parts.AuthMainButton
import com.habitspen.feature.auth.parts.AuthMessage
import com.habitspen.feature.auth.parts.AuthScaffold
import com.habitspen.feature.auth.parts.AuthSecondaryButton
import com.habitspen.feature.auth.parts.Trailing
import com.habitspen.feature.auth.parts.formatCountdown
import com.habitspen.feature.auth.parts.withStrong

/** **Enter the code.**: six boxes for the code from the email. */
@Composable
internal fun CodePage(state: CodeUiState, email: String, onEvent: (CodeEvent) -> Unit, onBack: () -> Unit) {
    AuthScaffold(onBack = onBack) {
        ResetHeading(
            title = stringResource(R.string.auth_code_title),
            line = withStrong(
                body = stringResource(R.string.auth_code_line, email),
                part = email,
                ink = HpTheme.colors.ink,
            ),
        )
        Spacer(modifier = Modifier.height(26.dp))
        CodeBoxes(state = state, onTyped = { onEvent(CodeEvent.Typed(it)) })
        CodeMessage(state)
        Spacer(modifier = Modifier.height(28.dp))
        AuthMainButton(
            spoken = stringResource(R.string.auth_code_verify),
            onClick = { onEvent(CodeEvent.Check) },
            trailing = when {
                state.phase == CodePhase.ACCEPTED -> Trailing.TICK
                state.phase == CodePhase.VERIFYING -> Trailing.SPINNER
                else -> Trailing.ARROW
            },
        )
        Spacer(modifier = Modifier.height(16.dp))
        ResendLine(state = state, onEvent = onEvent)
        Spacer(modifier = Modifier.height(14.dp))
        AuthSecondaryButton(
            text = stringResource(R.string.auth_code_other_email),
            onClick = onBack,
            enabled = state.phase != CodePhase.VERIFYING && state.phase != CodePhase.ACCEPTED,
        )
    }
}

@Composable
private fun CodeMessage(state: CodeUiState) {
    val mistake = mistakeText(state.mistake)
    val note = when (state.note) {
        null -> null
        CodeNote.SENT_AGAIN -> stringResource(R.string.auth_code_sent)
        CodeNote.TRY_NOW -> stringResource(R.string.auth_try_again_now)
    }
    AuthMessage(text = mistake ?: note, isError = mistake != null)
}

// Reason: the row under the boxes wraps in large text.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResendLine(state: CodeUiState, onEvent: (CodeEvent) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = stringResource(R.string.auth_code_none),
            style = HpType.body(sizeSp = 15f, weight = FontWeight.Medium, color = HpTheme.colors.muted),
        )
        Spacer(modifier = Modifier.width(4.dp))
        val resend = when {
            state.isResending -> stringResource(R.string.auth_code_sending)
            state.resendWait > 0 -> stringResource(R.string.auth_code_resend_in, formatCountdown(state.resendWait))
            else -> stringResource(R.string.auth_code_resend)
        }
        AuthInlineAction(
            text = resend,
            onClick = { onEvent(CodeEvent.Resend) },
            enabled = !state.isResending && state.resendWait == 0 && state.phase == CodePhase.IDLE,
        )
    }
}
