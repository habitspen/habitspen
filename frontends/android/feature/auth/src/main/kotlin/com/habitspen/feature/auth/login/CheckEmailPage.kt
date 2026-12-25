package com.habitspen.feature.auth.login

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.auth.R
import com.habitspen.feature.auth.burst.AuthBurst
import com.habitspen.feature.auth.parts.AuthMainButton
import com.habitspen.feature.auth.parts.AuthMessage
import com.habitspen.feature.auth.parts.AuthScaffold
import com.habitspen.feature.auth.parts.AuthSecondaryButton
import com.habitspen.feature.auth.parts.asShare
import com.habitspen.feature.auth.parts.formatCountdown
import com.habitspen.feature.auth.parts.withStrong

private const val ENTRANCE_MS = 780
private val RISE = 12.dp
private val EMBLEM = 76.dp
private val EMBLEM_CORNERS = 20.dp

/** When each part of the page comes, as shares of the entrance. */
private class Stagger(val start: Float, val end: Float) {
    fun at(progress: Float): Float = HpEasing.EaseOut.transform(
        ((progress - start) / (end - start)).asShare(),
    )
}

private val TITLE = Stagger(start = 0.16f, end = 0.54f)
private val TEXT = Stagger(start = 0.24f, end = 0.66f)
private val BUTTONS = Stagger(start = 0.34f, end = 0.78f)

/** **Check your email.**, after signing up: the address the confirmation link went to. */
@Composable
internal fun CheckEmailPage(state: LogInUiState, address: String, onEvent: (LogInEvent) -> Unit) {
    val entrance = remember { Animatable(0f) }
    val spec = HpTheme.motion.motionTween<Float>(ENTRANCE_MS, LinearEasing)
    LaunchedEffect(Unit) { entrance.animateTo(1f, spec) }
    val progress = { entrance.value }
    // Back goes to logging in, not out of the app.
    BackHandler { onEvent(LogInEvent.BackToLogIn) }

    AuthScaffold(onBack = null) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Emblem(progress)
            Title(Modifier.arrives(progress, TITLE))
            Spacer(modifier = Modifier.height(10.dp))
            Words(state = state, address = address, modifier = Modifier.arrives(progress, TEXT))
        }
        Spacer(modifier = Modifier.height(28.dp))
        Buttons(state = state, onEvent = onEvent, modifier = Modifier.arrives(progress, BUTTONS))
    }
}

/** Fades in and comes up the last few dp. */
private fun Modifier.arrives(progress: () -> Float, part: Stagger): Modifier = graphicsLayer {
    val at = part.at(progress())
    alpha = at
    translationY = RISE.toPx() * (1f - at)
}

@Composable
private fun Emblem(progress: () -> Float) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(EMBLEM_CORNERS)
    AuthBurst(progress = progress, emblemSize = EMBLEM, corners = EMBLEM_CORNERS) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(color = colors.card, shape = shape)
                .border(width = 1.dp, color = colors.line, shape = shape),
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(HpHabitIcons.MAIL, size = 34.dp, tint = colors.ink)
        }
    }
}

@Composable
private fun Title(modifier: Modifier) {
    HpPageTitle(
        title = stringResource(R.string.auth_check_title),
        modifier = modifier.semantics { heading() },
        fontSizeSp = 40f,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun Words(state: LogInUiState, address: String, modifier: Modifier) {
    val colors = HpTheme.colors
    val style = HpType.body(
        sizeSp = 16f,
        color = colors.muted,
        textAlign = TextAlign.Center,
        lineHeightMultiple = 1.45f,
    )
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val body = stringResource(
            if (state.isGuest) R.string.auth_check_body_guest else R.string.auth_check_body,
            address,
        )
        BasicText(text = withStrong(body = body, part = address, ink = colors.ink), style = style)
        Spacer(modifier = Modifier.height(10.dp))
        BasicText(text = stringResource(R.string.auth_check_spam), style = style)
    }
}

@Composable
private fun Buttons(state: LogInUiState, onEvent: (LogInEvent) -> Unit, modifier: Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        val back = stringResource(R.string.auth_back_to_log_in)
        AuthMainButton(spoken = back, onClick = { onEvent(LogInEvent.BackToLogIn) })
        Spacer(modifier = Modifier.height(10.dp))
        val again = when {
            state.isBusy -> stringResource(R.string.auth_sending)
            state.resendWait > 0 -> stringResource(R.string.auth_send_again_in, formatCountdown(state.resendWait))
            else -> stringResource(R.string.auth_send_again)
        }
        AuthSecondaryButton(
            text = again,
            onClick = { onEvent(LogInEvent.SendAgain) },
            enabled = !state.isBusy && state.resendWait == 0,
        )
        val mistake = state.mistake?.words as? Words.Said
        val note = state.note as? Note.Said
        AuthMessage(text = mistake?.text ?: note?.text, isError = mistake != null)
    }
}
