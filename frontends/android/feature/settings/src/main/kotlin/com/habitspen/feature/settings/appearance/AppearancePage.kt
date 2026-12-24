package com.habitspen.feature.settings.appearance

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.ui.ToastWords
import com.habitspen.core.ui.saveFailedText
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.SectionHeading
import com.habitspen.feature.settings.page.SettingsPageFrame

@Composable
internal fun AppearanceScreen(
    viewModel: AppearanceViewModel,
    onBack: () -> Unit,
    onToast: (ToastWords) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val failure = state.failure
    if (failure != null) {
        val words = saveFailedText(failure)
        val say by rememberUpdatedState(onToast)
        LaunchedEffect(words) {
            say(ToastWords(words))
            viewModel.onEvent(AppearanceEvent.FailureShown)
        }
    }
    AppearanceContent(state = state, onEvent = viewModel::onEvent, onBack = onBack, modifier = modifier)
}

/** Theme, accent colour, and motion and feel (ST-03). */
@Composable
internal fun AppearanceContent(
    state: AppearanceUiState,
    onEvent: (AppearanceEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val choose = { setting: DeviceSetting -> onEvent(AppearanceEvent.Choose(setting)) }
    val appearance = state.appearance
    SettingsPageFrame(title = stringResource(R.string.settings_appearance), onBack = onBack, modifier = modifier) {
        SectionHeading(stringResource(R.string.settings_theme_heading))
        ThemeCards(
            selected = appearance.theme,
            accent = appearance.accent,
            onSelect = { choose(DeviceSetting.Theme(it)) },
            modifier = Modifier.padding(top = HpSpace.M, bottom = HpSpace.XL),
        )
        SectionHeading(stringResource(R.string.settings_accent_heading))
        AccentCard(
            selected = appearance.accent,
            onSelect = { choose(DeviceSetting.Accent(it)) },
            modifier = Modifier.padding(top = HpSpace.M, bottom = HpSpace.XL),
        )
        SectionHeading(stringResource(R.string.settings_feel_heading))
        FeelCard(appearance = appearance, onChoose = choose, modifier = Modifier.padding(top = HpSpace.M))
        Column(modifier = Modifier.padding(start = HpSpace.XS, top = 10.dp, end = HpSpace.XS)) {
            BasicText(
                text = stringResource(R.string.settings_appearance_note),
                style = HpType.body(sizeSp = 14f, color = HpTheme.colors.muted),
            )
        }
    }
}
