package com.habitspen.feature.auth.login

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.habitspen.core.data.SessionEnd
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.auth.R
import com.habitspen.feature.auth.parts.AuthField
import com.habitspen.feature.auth.parts.AuthMainButton
import com.habitspen.feature.auth.parts.AuthMainLabel
import com.habitspen.feature.auth.parts.AuthMessage
import com.habitspen.feature.auth.parts.AuthPasswordField
import com.habitspen.feature.auth.parts.AuthScaffold
import com.habitspen.feature.auth.parts.AuthSecondaryButton
import com.habitspen.feature.auth.parts.FieldSpec
import com.habitspen.feature.auth.parts.MessageAction
import com.habitspen.feature.auth.parts.ModeSwap
import com.habitspen.feature.auth.parts.Reveal
import com.habitspen.feature.auth.parts.SwapStep
import com.habitspen.feature.auth.parts.Trailing
import com.habitspen.feature.auth.parts.formatCountdown
import com.habitspen.feature.auth.parts.formatRateLimitMessage

private const val NAME_LIMIT = 100

private val TITLE_STEP = SwapStep(dx = 18.dp, delayMs = 110)
private val BUTTON_STEP = SwapStep(dx = 14.dp, delayMs = 70)
private val AUX_STEP = SwapStep(dx = 8.dp, delayMs = 190)

/** Where the page leads that isn't a change of its own state. */
internal class LogInLinks(
    /** Null when this is the first page and has nothing under it. */
    val onBack: (() -> Unit)?,
    val onForgotPassword: () -> Unit,
    val onTerms: () -> Unit,
    val onPrivacy: () -> Unit,
)

private val TITLE_SLACK = 2.dp

/** Logging in and signing up on one page (`login_screen.dart`). */
@Composable
internal fun LogInScreen(state: LogInUiState, onEvent: (LogInEvent) -> Unit, links: LogInLinks) {
    AuthScaffold(
        onBack = links.onBack,
        footer = { ServerFooter(state = state, onEvent = onEvent) },
    ) {
        Heading(state)
        if (state.canSignUp) {
            Spacer(modifier = Modifier.height(22.dp))
            ModeToggle(signUp = state.signUp, onSelect = { onEvent(LogInEvent.SwitchMode(it)) })
        }
        Spacer(modifier = Modifier.height(20.dp))
        Fields(state = state, onEvent = onEvent)
        MessageLine(state = state, onEvent = onEvent, onForgotPassword = links.onForgotPassword)
        Spacer(modifier = Modifier.height(8.dp))
        BelowFields(state = state, onForgotPassword = links.onForgotPassword)
        Spacer(modifier = Modifier.height(26.dp))
        SubmitButton(state = state, onEvent = onEvent)
        Reveal(visible = state.signUp, dy = 6.dp, delayMs = 160) {
            Terms(onTerms = links.onTerms, onPrivacy = links.onPrivacy)
        }
        StartWithoutAccount(state = state, isFirst = links.onBack == null, onEvent = onEvent)
    }
}

@Composable
private fun Heading(state: LogInUiState) {
    ModeSwap(signUp = state.signUp, step = TITLE_STEP) { signUp ->
        val (title, line) = when {
            !state.isGuest && signUp -> R.string.auth_signup_title to R.string.auth_signup_line
            !state.isGuest -> R.string.auth_login_title to R.string.auth_login_line
            signUp -> R.string.auth_guest_signup_title to R.string.auth_guest_signup_line
            state.waitingEmail != null -> R.string.auth_pending_title to R.string.auth_pending_line
            else -> R.string.auth_guest_login_title to R.string.auth_guest_login_line
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            HpPageTitle(
                title = stringResource(title),
                modifier = Modifier.semantics { heading() }.reachesPast(TITLE_SLACK),
                fontSizeSp = 42f,
            )
            Spacer(modifier = Modifier.height(6.dp))
            BasicText(
                text = stringResource(line),
                style = HpType.body(
                    sizeSp = 17f,
                    weight = FontWeight.Normal,
                    color = HpTheme.colors.muted,
                    lineHeightMultiple = 1.43f,
                ),
            )
        }
    }
}

/**
 * Lets a line be [slack] wider than the page. Android measures *Create an account.* 1 dp wider than
 * the 344 there are on a phone 384 wide, where today's app has it on one line.
 */
private fun Modifier.reachesPast(slack: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + slack.roundToPx()))
    layout(width = constraints.constrainWidth(placeable.width), height = placeable.height) {
        placeable.place(x = 0, y = 0)
    }
}

@Composable
private fun ColumnScope.Fields(state: LogInUiState, onEvent: (LogInEvent) -> Unit) {
    val mistake = state.mistake?.takeIf { !it.isUnconfirmed }
    Reveal(visible = state.signUp, dy = (-8).dp, delayMs = 120) {
        AuthField(
            value = state.name,
            onValueChange = { onEvent(LogInEvent.Typed(LogInField.NAME, it)) },
            spec = FieldSpec(
                label = stringResource(R.string.auth_field_name),
                hint = stringResource(R.string.auth_field_name_hint),
                capitalization = KeyboardCapitalization.Words,
                contentType = ContentType.PersonFullName,
                maxLength = NAME_LIMIT,
            ),
            modifier = Modifier.padding(bottom = 10.dp),
        )
    }
    AuthField(
        value = state.email,
        onValueChange = { onEvent(LogInEvent.Typed(LogInField.EMAIL, it)) },
        spec = FieldSpec(
            label = stringResource(R.string.auth_field_email),
            hint = stringResource(R.string.auth_field_email_hint),
            keyboard = KeyboardType.Email,
            contentType = if (state.signUp) ContentType.EmailAddress else ContentType.Username,
        ),
        invalid = mistake?.blame == Blame.EMAIL || mistake?.blame == Blame.BOTH,
    )
    Spacer(modifier = Modifier.height(10.dp))
    AuthPasswordField(
        value = state.password,
        onValueChange = { onEvent(LogInEvent.Typed(LogInField.PASSWORD, it)) },
        spec = FieldSpec(
            label = stringResource(R.string.auth_field_password),
            hint = stringResource(R.string.auth_field_password_hint),
            action = ImeAction.Done,
            contentType = if (state.signUp) ContentType.NewPassword else ContentType.Password,
        ),
        invalid = mistake?.blame == Blame.PASSWORD || mistake?.blame == Blame.BOTH,
        onDone = { onEvent(LogInEvent.Submit) },
    )
}

/** The one line under the fields: the first of the things there are to say. */
@Composable
private fun MessageLine(state: LogInUiState, onEvent: (LogInEvent) -> Unit, onForgotPassword: () -> Unit) {
    val mistake = state.mistake
    val note = state.note
    when {
        mistake != null && !mistake.isUnconfirmed -> AuthMessage(
            text = mistakeText(mistake.words, signUp = state.signUp, wait = state.submitWait),
            isError = true,
            actions = if (mistake.blame == Blame.EMAIL && mistake.words is Words.Said) {
                takenActions(state, onEvent, onForgotPassword)
            } else {
                emptyList()
            },
        )

        note != null -> AuthMessage(text = noteText(note), isError = false)

        mistake != null -> AuthMessage(
            text = mistakeText(mistake.words, signUp = state.signUp, wait = state.submitWait),
            isError = false,
            actions = listOf(newLinkAction(state, onEvent)),
        )

        state.ended != null -> AuthMessage(text = endedText(state.ended), isError = false)

        state.isGuest && !state.signUp && state.waitingEmail != null -> AuthMessage(
            text = stringResource(R.string.auth_waiting, state.waitingEmail),
            isError = false,
        )

        else -> AuthMessage(text = null, isError = false)
    }
}

@Composable
private fun takenActions(
    state: LogInUiState,
    onEvent: (LogInEvent) -> Unit,
    onForgotPassword: () -> Unit,
): List<MessageAction> = listOfNotNull(
    MessageAction(stringResource(R.string.auth_log_in), isEnabled = true) {
        onEvent(LogInEvent.SwitchMode(false))
    },
    MessageAction(stringResource(R.string.auth_forgot), isEnabled = true, onForgotPassword)
        .takeIf { state.canReset },
)

@Composable
private fun newLinkAction(state: LogInUiState, onEvent: (LogInEvent) -> Unit): MessageAction {
    val text = when {
        state.isBusy -> stringResource(R.string.auth_sending)
        state.resendWait > 0 -> stringResource(R.string.auth_send_link_in, formatCountdown(state.resendWait))
        else -> stringResource(R.string.auth_send_link)
    }
    return MessageAction(text, isEnabled = !state.isBusy && state.resendWait == 0) {
        onEvent(LogInEvent.SendNewLink)
    }
}

@Composable
private fun mistakeText(words: Words, signUp: Boolean, wait: Int): String = when (words) {
    is Words.Said -> if (wait > 0) formatRateLimitMessage(words.text, wait) else words.text
    Words.Empty -> stringResource(if (signUp) R.string.auth_empty_signup else R.string.auth_empty_login)
    Words.ShortPassword -> stringResource(R.string.auth_short_password)
}

@Composable
private fun noteText(note: Note): String = when (note) {
    is Note.Said -> note.text
    Note.Confirmed -> stringResource(R.string.auth_confirmed)
    Note.TryAgainNow -> stringResource(R.string.auth_try_again_now)
}

@Composable
private fun endedText(ended: SessionEnd): String = stringResource(
    when (ended) {
        SessionEnd.SIGNED_OUT -> R.string.auth_ended_signed_out
        SessionEnd.ACCOUNT_DELETED -> R.string.auth_ended_account_deleted
        SessionEnd.DELETED_HERE -> R.string.auth_ended_deleted_here
        SessionEnd.FINISH_MOVE -> R.string.auth_ended_finish_move
    },
)

/** **Forgot password?** on the right, or how long a new password has to be on the left. */
@Composable
private fun BelowFields(state: LogInUiState, onForgotPassword: () -> Unit) {
    val colors = HpTheme.colors
    ModeSwap(
        signUp = state.signUp,
        step = AUX_STEP,
        modifier = Modifier.fillMaxWidth(),
    ) { signUp ->
        // Both lines sit in the middle of a row 48 dp tall, as in today's app.
        Box(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
            if (signUp) {
                Row(modifier = Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    HpIcon(HpUiIcons.INFO, size = 16.dp, tint = colors.accent)
                    Spacer(modifier = Modifier.width(6.dp))
                    BasicText(
                        text = stringResource(R.string.auth_at_least),
                        style = HpType.body(sizeSp = 14f, color = colors.muted),
                    )
                }
            } else if (state.canReset) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .hpPress(onClick = onForgotPassword, pressedScale = 0.96f)
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = stringResource(R.string.auth_forgot),
                        style = HpType.label(sizeSp = 15f, color = colors.ink),
                    )
                }
            }
        }
    }
}

@Composable
private fun SubmitButton(state: LogInUiState, onEvent: (LogInEvent) -> Unit) {
    val trailing = when {
        state.isDone -> Trailing.TICK
        state.isBusy -> Trailing.SPINNER
        else -> Trailing.ARROW
    }
    val enabled = state.submitWait == 0
    val waiting = stringResource(R.string.auth_try_again_in, formatCountdown(state.submitWait))
    val logIn = stringResource(R.string.auth_log_in)
    val create = stringResource(R.string.auth_create)
    fun words(signUp: Boolean) = when {
        !enabled -> waiting
        signUp -> create
        else -> logIn
    }
    AuthMainButton(
        spoken = words(state.signUp),
        onClick = { onEvent(LogInEvent.Submit) },
        enabled = enabled,
        trailing = trailing,
    ) {
        ModeSwap(signUp = state.signUp, step = BUTTON_STEP, alignment = Alignment.Center) { signUp ->
            AuthMainLabel(text = words(signUp), enabled = enabled, trailing = trailing)
        }
    }
}

@Composable
private fun StartWithoutAccount(state: LogInUiState, isFirst: Boolean, onEvent: (LogInEvent) -> Unit) {
    Spacer(modifier = Modifier.height(12.dp))
    if (!isFirst || !state.hasNoData) return
    AuthSecondaryButton(
        text = stringResource(R.string.auth_welcome_guest),
        onClick = { onEvent(LogInEvent.StartWithoutAccount) },
        enabled = !state.isBusy,
    )
}
