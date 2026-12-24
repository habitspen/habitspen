package com.habitspen.feature.settings.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.BackWords
import com.habitspen.feature.settings.page.SettingsPageFrame
import com.habitspen.feature.settings.page.settingsCard

/** **Open-source licences**: a row for each thing, which opens its licence. */
@Composable
internal fun LicencesPage(onBack: () -> Unit, onOpen: (LicenceText) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    SettingsPageFrame(
        title = stringResource(R.string.settings_licences),
        onBack = onBack,
        modifier = modifier,
        back = BackWords(label = R.string.settings_back_about, spoken = R.string.settings_back_about_spoken),
    ) {
        Column(modifier = Modifier.fillMaxWidth().settingsCard(colors)) {
            licenceRows.forEachIndexed { index, row ->
                if (index > 0) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = HpSpace.L).height(1.dp).background(colors.line))
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .hpPress(onClick = { onOpen(row.licence) }, pressedScale = 0.98f)
                        .heightIn(min = 56.dp)
                        .padding(horizontal = HpSpace.L, vertical = HpSpace.M),
                ) {
                    BasicText(
                        text = stringResource(row.name),
                        style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.ink),
                    )
                    BasicText(
                        text = stringResource(
                            R.string.licence_row_line,
                            stringResource(row.maker),
                            stringResource(row.licence.title),
                        ),
                        style = HpType.body(sizeSp = 14f, color = colors.muted),
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

/** The words of one licence. */
@Composable
internal fun LicenceTextPage(licence: LicenceText, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    // A few thousand letters from the app's own files.
    val words = remember(licence, resources) {
        resources.openRawResource(licence.words).bufferedReader().use { it.readText() }
    }
    SettingsPageFrame(
        title = stringResource(licence.title),
        onBack = onBack,
        modifier = modifier,
        back = BackWords(label = R.string.settings_back_licences, spoken = R.string.settings_back_licences_spoken),
    ) {
        BasicText(
            text = words,
            style = HpType.body(sizeSp = 14f, color = HpTheme.colors.muted, lineHeightMultiple = 1.45f),
        )
    }
}
