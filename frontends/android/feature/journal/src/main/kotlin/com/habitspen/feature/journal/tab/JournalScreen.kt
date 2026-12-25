package com.habitspen.feature.journal.tab

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpSideInsets
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.JournalId
import com.habitspen.core.ui.download.LocalSyncNews

/** Room under the list for the two floating buttons. */
private val LIST_TAIL = 72.dp
private val TURNS_AFTER = 6.dp
private val GLIDES = 16.dp
private val NEAR_TOP = 8.dp
private val SCROLLED_PAST = 2.dp
private const val LINE_FADE_MS = 160

/** What the tab asks its host to do. */
internal data class JournalActions(
    /** Opens the writer for a new entry in the journal given, or in the main one with null. */
    val onWrite: (JournalId?) -> Unit,
)

/** The Journal tab without its sheets, which sit over the tab bar (`journal_screen.dart`). */
@Composable
internal fun JournalContent(
    state: JournalUiState,
    onEvent: (JournalEvent) -> Unit,
    actions: JournalActions,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState()
    val jump = rememberScrollJump(list)
    Box(modifier = modifier.fillMaxSize().hpSideInsets()) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            JournalHeader(state = state, onEvent = onEvent)
            val putSearchAway = rememberSearchPutAway(search = state.search, list = list, onEvent = onEvent)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(putSearchAway) { detectTapGestures { putSearchAway() } },
            ) {
                Body(state = state, onEvent = onEvent, actions = actions, list = list, jump = jump, bottomInset)
                ScrolledLine(list)
            }
        }
        if (!state.isReading) FloatingButtons(state.days, list, jump, { actions.onWrite(state.scope) }, bottomInset)
    }
}

/**
 * A tap beside the search pill or a finger on the list takes the keyboard away, and the pill too when
 * nothing is typed in it.
 */
@Composable
private fun rememberSearchPutAway(
    search: SearchState,
    list: LazyListState,
    onEvent: (JournalEvent) -> Unit,
): () -> Unit {
    val focus = LocalFocusManager.current
    val latest by rememberUpdatedState(search)
    val send by rememberUpdatedState(onEvent)
    val putAway = remember(focus) {
        {
            focus.clearFocus()
            if (latest.open && latest.text.isEmpty()) send(JournalEvent.CloseSearch)
        }
    }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) {
        if (dragged) putAway()
    }
    return putAway
}

/**
 * A list that stands at its top stays there when days come in above. It would hold on to the row it
 * showed, and an entry just written would be hidden over it.
 */
@Composable
private fun StayAtTop(days: List<JournalDay>, list: LazyListState) {
    val nearTop = with(LocalDensity.current) { NEAR_TOP.roundToPx() }
    // Runs before the new days are laid out, so the list still says where it was.
    DisposableEffect(days) {
        if (list.isAtTop(nearTop)) {
            list.requestScrollToItem(index = 0, scrollOffset = list.firstVisibleItemScrollOffset)
        }
        onDispose { }
    }
}

private fun LazyListState.isAtTop(nearTop: Int): Boolean =
    firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset <= nearTop

@Composable
private fun rememberScrollJump(list: LazyListState): ScrollJump {
    val density = LocalDensity.current
    val jump = remember(list, density) {
        with(density) { ScrollJump(list, turnPx = TURNS_AFTER.toPx(), glidePx = GLIDES.toPx()) }
    }
    val nearTop = with(density) { NEAR_TOP.roundToPx() }
    LaunchedEffect(jump) {
        snapshotFlow {
            list.isAtTop(nearTop) to !list.canScrollForward
        }.collect { (atTop, atEnd) -> jump.settled(atTop = atTop, atEnd = atEnd) }
    }
    return jump
}

// Reason: the list takes what the screen holds: its state, what it asks for, where it is and its room.
@Suppress("LongParameterList")
@Composable
private fun Body(
    state: JournalUiState,
    onEvent: (JournalEvent) -> Unit,
    actions: JournalActions,
    list: LazyListState,
    jump: ScrollJump,
    bottomInset: Dp,
) {
    val emptiness = state.emptiness
    val arriving = LocalSyncNews.current.arrivingRows
    // A journal that isn't here yet isn't empty; a search that finds nothing still says so.
    if (arriving != null && emptiness == Emptiness.NO_ENTRIES) {
        JournalArriving(rows = arriving)
        return
    }
    if (emptiness != null) {
        Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            EmptyJournal(
                emptiness = emptiness,
                onWrite = { actions.onWrite(state.scope) },
                onClear = { onEvent(JournalEvent.ClearAll) },
            )
        }
        return
    }
    StayAtTop(state.days, list)
    JournalEntries(
        days = state.days,
        arriving = arriving,
        list = list,
        bottomPadding = bottomInset + LIST_TAIL,
        onOpen = { onEvent(JournalEvent.OpenEntry(it)) },
        modifier = Modifier
            .nestedScroll(jump.connection)
            .graphicsLayer {
                val opacity = jump.opacity.value
                alpha = opacity
                translationY = jump.glideFrom * (1f - opacity)
            },
    )
}

/** A hairline under the header once the list has moved under it. */
@Composable
private fun BoxScope.ScrolledLine(list: LazyListState) {
    val past = with(LocalDensity.current) { SCROLLED_PAST.roundToPx() }
    val scrolled by remember(list, past) {
        derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > past }
    }
    val opacity = animateFloatAsState(
        targetValue = if (scrolled) 1f else 0f,
        animationSpec = HpTheme.motion.fade(LINE_FADE_MS),
        label = "JournalScrolledLine",
    )
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .height(1.dp)
            .graphicsLayer { alpha = opacity.value }
            .background(HpTheme.colors.line),
    )
}

/** The pen, and above it the button that jumps once the tenth entry is out of sight. */
// Reason: the buttons sit over the list they move, clear of the tab bar.
@Suppress("LongParameterList")
@Composable
private fun BoxScope.FloatingButtons(
    days: List<JournalDay>,
    list: LazyListState,
    jump: ScrollJump,
    onWrite: () -> Unit,
    bottomInset: Dp,
) {
    val tenth = remember(days) { tenthEntryPlace(days) }
    val latestTenth by rememberUpdatedState(tenth)
    val canJump by remember(list) {
        derivedStateOf {
            val past = latestTenth?.let { list.firstVisibleItemIndex > it } == true
            past && (list.canScrollForward || list.canScrollBackward)
        }
    }
    ScrollButton(
        isShown = canJump,
        jump = jump,
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = bottomInset + LIST_TAIL),
    )
    PenButton(
        onClick = onWrite,
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = bottomInset + 4.dp),
    )
}
