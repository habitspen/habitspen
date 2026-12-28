package com.habitspen.feature.auth.login

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpShadows
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.feature.auth.R
import com.habitspen.feature.auth.parts.AuthField
import com.habitspen.feature.auth.parts.FieldSpec
import com.habitspen.feature.auth.parts.Reveal
import kotlin.math.roundToInt

private val TOGGLE_HEIGHT = 56.dp
private val TOGGLE_INSET = 4.dp
private val TOGGLE_CORNERS = 28.dp
private const val SLIDE_MS = 360
private const val INK_MS = 260

/** **Log in | Sign up**: two words with a dark pill that slides to the chosen one. */
@Composable
internal fun ModeToggle(signUp: Boolean, onSelect: (signUp: Boolean) -> Unit) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val shape = RoundedCornerShape(TOGGLE_CORNERS)
    val at by animateFloatAsState(
        targetValue = if (signUp) 1f else 0f,
        animationSpec = motion.motionTween(SLIDE_MS, HpEasing.EaseOut),
        label = "modeToggle",
    )
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(TOGGLE_HEIGHT)
            .background(color = colors.card, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .hpTopHighlight(color = colors.hairTopHighlight, cornerRadius = TOGGLE_CORNERS)
            .padding(TOGGLE_INSET),
    ) {
        val half = maxWidth / 2
        Box(
            modifier = Modifier
                .offset { IntOffset(x = (half.toPx() * at).roundToInt(), y = 0) }
                .width(half)
                .fillMaxHeight()
                .hpShadows(shadows = colors.raisedShadows, shape = shape)
                .background(color = colors.reverse, shape = shape),
        )
        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            ToggleTab(stringResource(R.string.auth_log_in), !signUp, Modifier.weight(1f)) { onSelect(false) }
            ToggleTab(stringResource(R.string.auth_sign_up), signUp, Modifier.weight(1f)) { onSelect(true) }
        }
    }
}

@Composable
private fun ToggleTab(text: String, isChosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val ink by animateColorAsState(
        targetValue = if (isChosen) colors.reverseInk else colors.muted,
        animationSpec = HpTheme.motion.fade(INK_MS),
        label = "modeToggleInk",
    )
    Box(
        modifier = modifier
            .fillMaxHeight()
            .hpPress(onClick = onClick, pressedScale = 0.97f, role = Role.Tab)
            .semantics { selected = isChosen },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text = text, style = HpType.body(sizeSp = 16f, weight = FontWeight.SemiBold, color = ink))
    }
}

/** *By signing up you agree to the Terms and Privacy Policy.* */
@Composable
internal fun Terms(onTerms: () -> Unit, onPrivacy: () -> Unit) {
    val colors = HpTheme.colors
    val link = TextLinkStyles(style = SpanStyle(color = colors.accentText, fontWeight = FontWeight.SemiBold))
    val before = stringResource(R.string.auth_terms_before)
    val terms = stringResource(R.string.auth_terms)
    val and = stringResource(R.string.auth_terms_and)
    val privacy = stringResource(R.string.auth_privacy)
    val after = stringResource(R.string.auth_terms_after)
    val words = buildAnnotatedString {
        append(before)
        withLink(LinkAnnotation.Clickable("terms", link, LinkInteractionListener { onTerms() })) { append(terms) }
        append(and)
        withLink(LinkAnnotation.Clickable("privacy", link, LinkInteractionListener { onPrivacy() })) {
            append(privacy)
        }
        append(after)
    }
    BasicText(
        text = words,
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp),
        style = HpType.body(
            sizeSp = 14f,
            color = colors.muted,
            textAlign = TextAlign.Center,
            lineHeightMultiple = 1.6f,
        ),
    )
}

/** The round server button at the bottom right, and the address field it opens above itself. */
@Composable
internal fun ServerFooter(state: LogInUiState, onEvent: (LogInEvent) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Reveal(visible = state.showsServer, dy = 8.dp, delayMs = 0) {
            ServerField(server = state.server, onEvent = onEvent)
        }
        ServerButton(
            isOpen = state.showsServer,
            isActive = state.showsServer || state.hasOwnServer,
            onClick = { onEvent(LogInEvent.ToggleServer) },
            modifier = Modifier.align(Alignment.End),
        )
    }
}

/** The address of a server of one's own; it is asked what it offers once the field is left. */
@Composable
private fun ServerField(server: String, onEvent: (LogInEvent) -> Unit) {
    var wasFocused by remember { mutableStateOf(false) }
    AuthField(
        value = server,
        onValueChange = { onEvent(LogInEvent.Typed(LogInField.SERVER, it)) },
        spec = FieldSpec(
            label = stringResource(R.string.auth_server_url),
            hint = DEFAULT_SERVER,
            keyboard = KeyboardType.Uri,
            action = ImeAction.Done,
        ),
        modifier = Modifier
            .padding(bottom = 12.dp)
            .onFocusChanged {
                if (wasFocused && !it.hasFocus) onEvent(LogInEvent.ServerTyped)
                wasFocused = it.hasFocus
            },
        onDone = { onEvent(LogInEvent.ServerTyped) },
    )
}

@Composable
private fun ServerButton(isOpen: Boolean, isActive: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = HpTheme.colors
    val spoken = stringResource(if (isOpen) R.string.auth_server_hide else R.string.auth_server_show)
    Box(
        modifier = modifier
            .hpPress(onClick = onClick, pressedScale = 0.94f)
            .semantics {
                contentDescription = spoken
                toggleableState = ToggleableState(isOpen)
            }
            .size(44.dp)
            .hpTopHighlight(colors.hairTopHighlight, 22.dp)
            .background(color = if (colors.isDark) colors.card else colors.surface, shape = CircleShape)
            .border(
                width = 1.dp,
                color = if (isActive) colors.accent.copy(alpha = 0.55f) else colors.hairBorder,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = HpUiIcons.SERVER,
            size = 20.dp,
            tint = if (isActive) colors.ink else colors.muted,
            active = isActive,
            fillColor = colors.navFill,
            strokeWidth = 1.8f,
        )
    }
}
