package com.habitspen.feature.settings.page

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpSideInsets
import com.habitspen.core.designsystem.theme.HpBackdropFill
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.ui.page.BackPill
import com.habitspen.feature.settings.R

private val LINE_AFTER = 2.dp
private const val LINE_FADE_MS = 160

/** Where a page's way back leads: what it says, and what a screen reader says. */
internal class BackWords(val label: Int, val spoken: Int)

private val toSettings = BackWords(label = R.string.settings_back, spoken = R.string.settings_back_spoken)

/**
 * A page of Settings, over the tabs: the way back and the page's name stay, the rest scrolls
 * under them, with a hair line between once it has moved (`stage-c-screens.md §2`, ST-01).
 */
@Composable
internal fun SettingsPageFrame(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    back: BackWords = toSettings,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    val lineAfter = with(LocalDensity.current) { LINE_AFTER.toPx() }
    val isScrolled by remember(scroll, lineAfter) { derivedStateOf { scroll.value > lineAfter } }
    val line = animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = HpTheme.motion.fade(durationMs = LINE_FADE_MS),
        label = "SettingsHeaderLine",
    )
    Box(modifier = modifier.fillMaxSize()) {
        HpBackdropFill()
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().hpSideInsets()) {
            Column(
                modifier = Modifier.padding(start = HpSpace.TAB_PADDING, end = HpSpace.TAB_PADDING, top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(HpSpace.S),
            ) {
                BackPill(
                    label = stringResource(back.label),
                    spoken = stringResource(back.spoken),
                    onClick = onBack,
                )
                HpPageTitle(
                    title = stringResource(R.string.settings_page_title, title),
                    modifier = Modifier.padding(bottom = 14.dp),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .graphicsLayer { alpha = line.value }
                    .background(HpTheme.colors.line),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scroll)
                    .padding(start = HpSpace.TAB_PADDING, end = HpSpace.TAB_PADDING, top = HpSpace.S)
                    .navigationBarsPadding()
                    .padding(bottom = 40.dp),
                content = content,
            )
        }
    }
}
