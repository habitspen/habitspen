package com.habitspen.feature.auth.parts

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpCircleButton
import com.habitspen.core.designsystem.controls.hpSideInsets
import com.habitspen.core.designsystem.icons.HpBrandLockup
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpBackdropFill
import com.habitspen.core.ui.ScaleDown
import com.habitspen.feature.auth.R

private val SIDE = 20.dp
private val TOP = 16.dp
private val LEAST_BOTTOM = 20.dp
private val WIDEST = 420.dp

/**
 * The page all the account screens stand on (`HpAuthScaffold`): the logo, with a round **Back** in
 * front of it where [onBack] leads somewhere, the [content] below, and the [footer] at the bottom of
 * the screen. It scrolls when the keyboard leaves too little room, and dragging closes the keyboard.
 */
@Composable
internal fun AuthScaffold(
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        HpBackdropFill()
        val belowApp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottom = maxOf(a = LEAST_BOTTOM, b = belowApp + TOP)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
                .hpSideInsets()
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val least = (maxHeight - TOP - bottom).coerceAtLeast(0.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .closesKeyboardWhenDragged()
                    .verticalScroll(rememberScrollState())
                    .padding(start = SIDE, top = TOP, end = SIDE, bottom = bottom),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier.widthIn(max = WIDEST).fillMaxWidth().heightIn(min = least),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(8.dp))
                        LogoRow(onBack = onBack)
                        Spacer(modifier = Modifier.height(36.dp))
                        content()
                    }
                    if (footer != null) {
                        Box(modifier = Modifier.padding(top = SIDE)) { footer() }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogoRow(onBack: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            HpCircleButton(
                icon = HpUiIcons.LEFT,
                contentDescription = stringResource(R.string.auth_back),
                onClick = onBack,
                diameter = 44.dp,
                iconSize = 20.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Box(modifier = Modifier.weight(1f, fill = false)) {
            ScaleDown { HpBrandLockup(markSize = 52.dp) }
        }
    }
}

/** Closes the keyboard as a finger starts to scroll the page, and leaves the scrolling alone. */
@Composable
private fun Modifier.closesKeyboardWhenDragged(): Modifier {
    val focus = LocalFocusManager.current
    return pointerInput(focus) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val drag = awaitVerticalTouchSlopOrCancellation(down.id) { _, _ -> }
            if (drag != null) focus.clearFocus()
        }
    }
}
