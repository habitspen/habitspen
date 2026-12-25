package com.habitspen.feature.settings.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.model.trimWhiteSpace

private val AVATAR = 52.dp

/** The round mark beside who uses the phone; [mark] is drawn in its middle. */
@Composable
internal fun AvatarCircle(modifier: Modifier = Modifier, mark: @Composable () -> Unit) {
    Box(
        modifier = modifier.size(AVATAR).background(HpTheme.colors.avatarBackground, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        mark()
    }
}

/** The first letter of [shown], which is the account's name or else its address (`_accountInitial`). */
@Composable
internal fun Initial(shown: String) {
    val source = shown.trimWhiteSpace()
    // The first letter, which may take two chars.
    val end = if (source.isEmpty()) 0 else source.offsetByCodePoints(index = 0, codePointOffset = 1)
    val letter = if (end == 0) "?" else source.substring(startIndex = 0, endIndex = end).uppercase()
    BasicText(text = letter, style = HpType.display(sizeSp = 20f, color = HpColors.PureWhite).forName(letter))
}
