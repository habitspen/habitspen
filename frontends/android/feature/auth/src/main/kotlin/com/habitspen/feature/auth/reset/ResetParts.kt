package com.habitspen.feature.auth.reset

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.auth.R

/** A page's title with the line under it. */
@Composable
internal fun ResetHeading(title: String, line: AnnotatedString, sizeSp: Float = 40f) {
    HpPageTitle(title = title, modifier = Modifier.semantics { heading() }, fontSizeSp = sizeSp)
    Spacer(modifier = Modifier.height(8.dp))
    BasicText(
        text = line,
        style = HpType.body(
            sizeSp = 17f,
            weight = FontWeight.Normal,
            color = HpTheme.colors.muted,
            lineHeightMultiple = 1.4f,
        ),
    )
}

/** What [mistake] says. */
@Composable
internal fun mistakeText(mistake: ResetMistake?): String? = when (mistake) {
    null -> null
    is ResetMistake.Said -> mistake.text
    ResetMistake.NoEmail -> stringResource(R.string.auth_forgot_empty)
    ResetMistake.ShortCode -> stringResource(R.string.auth_code_short)
    ResetMistake.NoPassword -> stringResource(R.string.auth_new_empty)
    ResetMistake.Mismatch -> stringResource(R.string.auth_new_mismatch)
}
