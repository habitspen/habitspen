package com.habitspen.feature.settings.about

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpBrandMark
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.SettingsPageFrame
import com.habitspen.feature.settings.page.settingsCard

@Composable
internal fun AboutScreen(
    version: String,
    onBack: () -> Unit,
    onLicences: () -> Unit,
    onToast: (ToastWords) -> Unit,
    modifier: Modifier = Modifier,
    server: String? = null,
) {
    val context = LocalContext.current
    val failures = AboutLink.entries.associateWith { link ->
        stringResource(R.string.settings_no_browser, stringResource(link.sayAs()), link.addressOn(server))
    }
    AboutContent(
        version = version,
        server = server,
        onBack = onBack,
        onLicences = onLicences,
        onLink = { link ->
            if (!openLink(context, link, server)) onToast(ToastWords(failures.getValue(link), isLong = true))
        },
        modifier = modifier,
    )
}

/** Privacy, terms, help, the licences and the version, and [server] when it isn't the usual one (ST-08). */
@Composable
internal fun AboutContent(
    version: String,
    onBack: () -> Unit,
    onLicences: () -> Unit,
    onLink: (AboutLink) -> Unit,
    modifier: Modifier = Modifier,
    server: String? = null,
) {
    SettingsPageFrame(title = stringResource(R.string.settings_about), onBack = onBack, modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth().settingsCard(HpTheme.colors).padding(6.dp)) {
            AboutRow(
                icon = HpHabitIcons.SHIELD,
                title = stringResource(R.string.settings_privacy_policy),
                line = stringResource(R.string.settings_privacy_policy_line),
                trailing = HpUiIcons.EXTERNAL,
                onClick = { onLink(AboutLink.PRIVACY) },
            )
            AboutLine()
            AboutRow(
                icon = HpHabitIcons.BOOK,
                title = stringResource(R.string.settings_terms),
                line = stringResource(R.string.settings_terms_line),
                trailing = HpUiIcons.EXTERNAL,
                onClick = { onLink(AboutLink.TERMS) },
            )
            AboutLine()
            AboutRow(
                icon = HpUiIcons.INFO,
                title = stringResource(R.string.settings_help),
                line = stringResource(R.string.settings_help_line),
                trailing = HpUiIcons.EXTERNAL,
                onClick = { onLink(AboutLink.HELP) },
            )
            AboutLine()
            AboutRow(
                icon = HpHabitIcons.CODE,
                title = stringResource(R.string.settings_licences),
                line = stringResource(R.string.settings_licences_line),
                trailing = HpUiIcons.CR,
                onClick = onLicences,
            )
            AboutLine()
            AboutRow(
                icon = HpHabitIcons.PHONE,
                title = stringResource(R.string.settings_version),
                line = stringResource(R.string.settings_version_line, version),
                trailing = null,
                onClick = null,
            )
            if (server != null) {
                AboutLine()
                AboutRow(
                    icon = HpHabitIcons.GLOBE,
                    title = stringResource(R.string.settings_server),
                    line = server,
                    trailing = null,
                    onClick = null,
                )
            }
        }
        Brand(modifier = Modifier.fillMaxWidth().padding(top = 28.dp))
    }
}

@Composable
private fun AboutLine() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(HpTheme.colors.line))
}

// Reason: a row is its icon, two lines, what ends it and what it does.
@Suppress("LongParameterList")
@Composable
private fun AboutRow(icon: HpIconName, title: String, line: String, trailing: HpIconName?, onClick: (() -> Unit)?) {
    val colors = HpTheme.colors
    val press = if (onClick == null) {
        Modifier.semantics(mergeDescendants = true) {}
    } else {
        Modifier.hpPress(onClick = onClick, pressedScale = 0.97f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(press)
            .heightIn(min = 68.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        // 12 after the disc and 8 before the arrow, as in today's app.
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(end = 4.dp)
                .size(40.dp)
                .background(colors.raised, CircleShape)
                .border(width = 1.dp, color = colors.hairBorder, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(icon = icon, size = 20.dp, tint = colors.accentText)
        }
        Column(modifier = Modifier.weight(1f)) {
            BasicText(text = title, style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.ink))
            BasicText(
                text = line,
                style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.35f),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (trailing != null) HpIcon(icon = trailing, size = 18.dp, tint = colors.offSurface)
    }
}

/** The mark and the name, with a light **Pen** in the accent colour. */
@Composable
private fun Brand(modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val first = stringResource(R.string.settings_brand_first)
    val second = stringResource(R.string.settings_brand_second)
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        HpBrandMark(size = 72.dp)
        BasicText(
            text = buildAnnotatedString {
                append(first)
                withStyle(SpanStyle(color = colors.accentText, fontWeight = FontWeight.Light)) { append(second) }
            },
            style = HpType.display(sizeSp = 20f, color = colors.ink),
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

private fun AboutLink.sayAs(): Int = when (this) {
    AboutLink.PRIVACY -> R.string.settings_label_policy
    AboutLink.TERMS -> R.string.settings_label_terms
    AboutLink.HELP -> R.string.settings_label_help
}
