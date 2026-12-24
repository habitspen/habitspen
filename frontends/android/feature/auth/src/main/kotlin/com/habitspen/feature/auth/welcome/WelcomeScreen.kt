package com.habitspen.feature.auth.welcome

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpSideInsets
import com.habitspen.core.designsystem.icons.HpBrandLockup
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.ui.ScaleDown
import com.habitspen.feature.auth.R

private val NARROW = 350.dp
private val SHORT = 680.dp
private val WIDEST = 420.dp

/** The text and the preview are laid out at least this wide, and scaled down where that is too much. */
private val LEAST_LAID_OUT = 320.dp

/** Sizes on a roomy phone, and the tighter ones on a short or narrow phone. */
internal class WelcomeSizes(val isCompact: Boolean, val isNarrow: Boolean) {
    val side: Dp = if (isNarrow) 14.dp else 20.dp
    val top: Dp = pick(roomy = 12.dp, compact = 6.dp)
    val afterLogo: Dp = pick(roomy = 14.dp, compact = 8.dp)
    val afterPreview: Dp = pick(roomy = 18.dp, compact = 10.dp)
    val afterHeadline: Dp = pick(roomy = 10.dp, compact = 6.dp)
    val beforeButtons: Dp = pick(roomy = 14.dp, compact = 10.dp)
    val betweenButtons: Dp = pick(roomy = 8.dp, compact = 6.dp)
    val primaryHeight: Dp = pick(roomy = 56.dp, compact = 52.dp)
    val secondaryHeight: Dp = pick(roomy = 52.dp, compact = 48.dp)

    fun pick(roomy: Dp, compact: Dp): Dp = if (isCompact) compact else roomy
}

/** The page behind Welcome; on Liquid Glass the app's own background shows through. */
private fun HpColors.pageBehind() = when {
    isGlass -> null
    isDark -> background
    else -> deskBackground
}

/**
 * The first screen of a fresh install (`welcome_screen.dart`): a small Today to try, and the two
 * ways in. It never scrolls: what doesn't fit above the buttons is scaled down.
 */
@Composable
internal fun WelcomeScreen(
    state: WelcomeUiState,
    onEvent: (WelcomeEvent) -> Unit,
    onLogIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val page = HpTheme.colors.pageBehind()
    val belowApp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottom = maxOf(a = 14.dp, b = belowApp + 10.dp)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .then(if (page == null) Modifier else Modifier.background(page))
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
            .hpSideInsets(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isNarrow = maxWidth < NARROW
        val sizes = WelcomeSizes(isCompact = maxHeight - bottom < SHORT || isNarrow, isNarrow = isNarrow)
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(start = sizes.side, top = sizes.top, end = sizes.side, bottom = bottom)
                .widthIn(max = WIDEST),
        ) {
            BoxWithConstraints(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val laidOut = maxOf(a = maxWidth, b = LEAST_LAID_OUT)
                ScaleDown {
                    Introduction(
                        state = state,
                        onEvent = onEvent,
                        sizes = sizes,
                        modifier = Modifier.width(laidOut),
                    )
                }
            }
            WaysIn(state = state, onEvent = onEvent, onLogIn = onLogIn, sizes = sizes)
        }
    }
}

@Composable
private fun Introduction(
    state: WelcomeUiState,
    onEvent: (WelcomeEvent) -> Unit,
    sizes: WelcomeSizes,
    modifier: Modifier,
) {
    val colors = HpTheme.colors
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        ScaleDown {
            HpBrandLockup(
                markSize = sizes.pick(roomy = 34.dp, compact = 30.dp),
                fontSizeSp = if (sizes.isCompact) 20f else 21f,
                gap = 9.dp,
            )
        }
        Spacer(modifier = Modifier.height(sizes.afterLogo))
        WelcomePreview(state = state, onEvent = onEvent, sizes = sizes)
        Spacer(modifier = Modifier.height(sizes.afterPreview))
        HpPageTitle(
            title = stringResource(R.string.auth_welcome_headline),
            modifier = Modifier.fillMaxWidth().semantics { heading() },
            fontSizeSp = if (sizes.isCompact) 31f else 35f,
            letterSpacingSp = -0.7f,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(sizes.afterHeadline))
        BasicText(
            text = stringResource(R.string.auth_welcome_line),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            style = HpType.body(
                sizeSp = if (sizes.isCompact) 15f else 16f,
                color = colors.muted,
                lineHeightMultiple = 1.38f,
            ).copy(textAlign = TextAlign.Center),
        )
    }
}

@Composable
private fun WaysIn(state: WelcomeUiState, onEvent: (WelcomeEvent) -> Unit, onLogIn: () -> Unit, sizes: WelcomeSizes) {
    val haptics = HpTheme.haptics
    Column(
        modifier = Modifier.padding(top = sizes.beforeButtons),
        verticalArrangement = Arrangement.spacedBy(sizes.betweenButtons),
    ) {
        StartButton(
            isStarting = state.isStarting,
            minHeight = sizes.primaryHeight,
            onClick = {
                haptics.light()
                onEvent(WelcomeEvent.StartWithoutAccount)
            },
        )
        LogInButton(enabled = !state.isStarting, minHeight = sizes.secondaryHeight, onClick = onLogIn)
    }
}
