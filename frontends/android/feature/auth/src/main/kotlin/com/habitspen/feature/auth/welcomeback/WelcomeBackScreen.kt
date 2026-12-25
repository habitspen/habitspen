package com.habitspen.feature.auth.welcomeback

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSpinner
import com.habitspen.core.designsystem.icons.HpBrandMark
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpBackdrop
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.groupDigits
import com.habitspen.core.ui.count.rememberCountUp
import com.habitspen.feature.auth.R
import com.habitspen.feature.auth.burst.AuthBurst
import com.habitspen.feature.auth.parts.asShare
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val GREETING_MS = 1550
private const val REDUCED_MS = 550L
private const val MOST_SYNC_WAIT_MS = 2_100L
private const val MOST_MOVE_WAIT_MS = 12_000L

private const val BURST_SHARE = 0.76f
private const val TITLE_FROM = 0.14f
private const val TITLE_SHARE = 0.30f
private const val LINE_FROM = 0.22f
private const val LINE_SHARE = 0.28f
private const val LEAVE_FROM = 0.84f
private const val LEAVE_GROWTH = 0.03f
private val TITLE_RISE = 14.dp
private val LINE_RISE = 10.dp
private val LEAVE_RISE = 8.dp
private val MARK = 84.dp
private val MARK_CORNERS = 21.dp

/** What the person reads: a greeting, a line under it, and while it waits, what has arrived. */
private class Words(val title: String, val line: String, val hint: String)

/**
 * The greeting over the app after logging in (`welcome_back_screen.dart`). It goes by itself; while
 * the account is still arriving it waits a little, and a tap or Back ends it at once.
 */
@Composable
internal fun WelcomeBackScreen(state: WelcomeBackUiState, isMoving: Boolean, onDone: () -> Unit) {
    val words = wordsOf(state, isMoving)
    val progress = remember { Animatable(0f) }
    var isWaiting by remember { mutableStateOf(false) }
    Timeline(
        progress = progress,
        isSyncing = state.isSyncing,
        isMoving = isMoving,
        onWait = { isWaiting = true },
        onDone,
    )
    val motion = HpTheme.motion
    val at = { progress.value }
    // The words are whole while it waits, and with no motion.
    val isStill = isWaiting || !motion.isFull
    val canLeave = motion.isFull && !isWaiting && !state.isSyncing

    HpBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(onDone) { detectTapGestures { onDone() } }
                .clearAndSetSemantics {
                    contentDescription = "${words.title} ${words.line}"
                    role = Role.Button
                    onClick(label = words.hint) {
                        onDone()
                        true
                    }
                }
                .systemBarsPadding()
                .padding(horizontal = 28.dp)
                .leaves(at = at, canLeave = canLeave),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AuthBurst(
                progress = {
                    if (motion.isFull) {
                        (at() / BURST_SHARE).asShare()
                    } else {
                        1f
                    }
                },
                emblemSize = MARK,
                corners = MARK_CORNERS,
            ) {
                HpBrandMark(size = MARK)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Greeting(words = words, isMoving = isMoving, isStill = isStill, progress = at)
            if (state.isSyncing) Arriving(rows = state.downloadedRows, isMoving = isMoving, isWaiting = isWaiting)
        }
    }
}

/** The greeting rises, grows a little and fades as it ends; while it waits it stays. */
private fun Modifier.leaves(at: () -> Float, canLeave: Boolean): Modifier = graphicsLayer {
    val gone = if (canLeave) {
        HpEasing.EaseIn.transform(((at() - LEAVE_FROM) / (1f - LEAVE_FROM)).asShare())
    } else {
        0f
    }
    alpha = 1f - gone
    translationY = -LEAVE_RISE.toPx() * gone
    scaleX = 1f + LEAVE_GROWTH * gone
    scaleY = scaleX
}

/** Runs the greeting, waits for the download as long as it may, and says when it is over. */
@Composable
private fun Timeline(
    progress: Animatable<Float, *>,
    isSyncing: Boolean,
    isMoving: Boolean,
    onWait: () -> Unit,
    onDone: () -> Unit,
) {
    val motion = HpTheme.motion
    val haptics = HpTheme.haptics
    val syncing by rememberUpdatedState(isSyncing)
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        haptics.light()
        if (motion.isFull) {
            progress.animateTo(1f, motion.motionTween(GREETING_MS, LinearEasing))
        } else {
            // Nothing moves, and the greeting still stays long enough to be read.
            progress.snapTo(1f)
            delay(REDUCED_MS)
        }
        if (syncing) {
            onWait()
            val most = if (isMoving) MOST_MOVE_WAIT_MS else MOST_SYNC_WAIT_MS
            withTimeoutOrNull(most) { snapshotFlow { syncing }.first { !it } }
        }
        done()
    }
}

@Composable
private fun wordsOf(state: WelcomeBackUiState, isMoving: Boolean): Words {
    val hint = stringResource(R.string.auth_tap_to_skip)
    if (isMoving) {
        return Words(
            title = stringResource(R.string.auth_moving_title),
            line = stringResource(R.string.auth_moving_line),
            hint = hint,
        )
    }
    val name = state.firstName
    val title = when {
        state.hasNoHabits && name == null -> stringResource(R.string.auth_welcome_first)
        state.hasNoHabits -> stringResource(R.string.auth_welcome_first_named, name.orEmpty())
        name == null -> stringResource(R.string.auth_welcome_again)
        else -> stringResource(R.string.auth_welcome_again_named, name)
    }
    val line = when {
        state.hasNoHabits -> R.string.auth_getting_ready
        state.isSyncing -> R.string.auth_downloading
        else -> R.string.auth_habits_ready
    }
    return Words(title, stringResource(line), hint)
}

@Composable
private fun Greeting(words: Words, isMoving: Boolean, isStill: Boolean, progress: () -> Float) {
    fun share(from: Float, length: Float): Float = if (isStill) {
        1f
    } else {
        HpEasing.EaseOut.transform(
            ((progress() - from) / length).asShare(),
        )
    }
    HpPageTitle(
        title = words.title,
        modifier = Modifier.graphicsLayer {
            alpha = share(from = TITLE_FROM, length = TITLE_SHARE)
            translationY = TITLE_RISE.toPx() * (1f - alpha)
        },
        fontSizeSp = if (isMoving) 30f else 38f,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(10.dp))
    BasicText(
        text = words.line,
        modifier = Modifier.graphicsLayer {
            alpha = share(from = LINE_FROM, length = LINE_SHARE)
            translationY = LINE_RISE.toPx() * (1f - alpha)
        },
        style = HpType.body(sizeSp = 16f, color = HpTheme.colors.muted, textAlign = TextAlign.Center),
    )
}

@Composable
private fun Arriving(rows: Int, isMoving: Boolean, isWaiting: Boolean) {
    val colors = HpTheme.colors
    val shown by rememberCountUp(rows)
    Spacer(modifier = Modifier.height(24.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        HpSpinner(size = 18.dp, strokeWidth = 2.2.dp, color = colors.accent)
        if (rows > 0 || isWaiting) {
            Spacer(modifier = Modifier.width(10.dp))
            val words = when {
                rows > 0 -> stringResource(R.string.auth_items_downloaded, groupDigits(shown))
                isMoving -> stringResource(R.string.auth_moving_data)
                else -> stringResource(R.string.auth_downloading)
            }
            BasicText(
                text = words,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.SemiBold,
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
    if (isWaiting) {
        Spacer(modifier = Modifier.height(16.dp))
        BasicText(
            text = stringResource(R.string.auth_tap_to_open),
            style = HpType.body(sizeSp = 14f, color = colors.muted, textAlign = TextAlign.Center),
        )
    }
}
