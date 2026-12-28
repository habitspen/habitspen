package com.habitspen.feature.journal.tab

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.controls.rememberEchoedTextState
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.feature.journal.R

private const val OPEN_MS = 240
private const val CLOSE_MS = 180

/** The search pill under the header. It comes down when the search circle is tapped. */
@Composable
internal fun SearchReveal(search: SearchState, onEvent: (JournalEvent) -> Unit) {
    val motion = HpTheme.motion
    AnimatedVisibility(
        visible = search.open,
        enter = expandVertically(motion.slide<IntSize>(OPEN_MS), expandFrom = Alignment.Top) +
            fadeIn(motion.fade(OPEN_MS, HpEasing.EaseOut)) +
            slideInVertically(motion.slide<IntOffset>(OPEN_MS)) { -it / GLIDE_SHARE },
        exit = shrinkVertically(motion.slide<IntSize>(CLOSE_MS), shrinkTowards = Alignment.Top) +
            fadeOut(motion.fade(CLOSE_MS, HpEasing.EaseOut)) +
            slideOutVertically(motion.slide<IntOffset>(CLOSE_MS)) { -it / GLIDE_SHARE },
    ) {
        SearchPill(text = search.text, onEvent = onEvent)
    }
}

/** The pill glides in from an eighth of its own height above. */
private const val GLIDE_SHARE = 8
private const val HINT_SP = 14f

@Composable
private fun SearchPill(text: String, onEvent: (JournalEvent) -> Unit) {
    val colors = HpTheme.colors
    val state = rememberEchoedTextState(value = text) { onEvent(JournalEvent.Search(it)) }
    val focus = remember { FocusRequester() }
    // A pill that comes back with its words, after a turned phone, waits to be tapped.
    LaunchedEffect(focus) {
        if (text.isEmpty()) focus.requestFocus()
    }
    val hint = stringResource(R.string.journal_search_hint)
    Row(
        modifier = Modifier
            .padding(top = HpSpace.M)
            .fillMaxWidth()
            .hpSurface(colors = colors, cornerRadius = HpRadii.FULL, color = colors.card)
            .defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HpIcon(
            icon = HpUiIcons.SEARCH,
            modifier = Modifier.padding(start = HpSpace.L, end = 10.dp),
            size = 18.dp,
            tint = colors.muted,
        )
        val style = HpType.body(
            sizeSp = 15f,
            weight = FontWeight.Medium,
            color = colors.ink,
            letterSpacingSp = HpType.FIELD_SPACING,
            lineHeightMultiple = HpType.FIELD_LINE,
        )
        BasicTextField(
            state = state,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focus)
                .semantics { contentDescription = hint }
                .padding(top = HpSpace.M, bottom = HpSpace.M, end = if (text.isEmpty()) HpSpace.L else HpSpace.XS),
            textStyle = style,
            cursorBrush = SolidColor(colors.accent),
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            decorator = TextFieldDecorator { inner ->
                Box {
                    if (state.text.isEmpty()) {
                        BasicText(
                            text = hint,
                            style = style.copy(fontSize = HpType.sp(HINT_SP), color = colors.placeholder),
                            maxLines = 1,
                        )
                    }
                    inner()
                }
            },
        )
        if (text.isNotEmpty()) ClearButton(onClick = { state.setTextAndPlaceCursorAtEnd("") })
    }
}

@Composable
private fun ClearButton(onClick: () -> Unit) {
    val label = stringResource(R.string.journal_clear_search)
    Box(
        modifier = Modifier
            .semantics { contentDescription = label }
            .hpPress(onClick = onClick, minTapSize = 44.dp),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = HpUiIcons.CLOSE,
            modifier = Modifier.padding(horizontal = HpSpace.M),
            size = 16.dp,
            tint = HpTheme.colors.muted,
        )
    }
}
