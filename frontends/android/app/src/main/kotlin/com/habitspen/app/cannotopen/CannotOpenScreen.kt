package com.habitspen.app.cannotopen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.habitspen.app.R
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.icons.HpBrandMark
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType

private const val TITLE_SP = 24f
private const val BODY_SP = 16f
private const val BODY_LINE_MULT = 1.45f
private const val CODE_SP = 14f

/**
 * Shown when `habits.db` cannot be opened. Uses Light, Orange, and the phone's text size because
 * `meta` cannot be read; never offers to wipe or start empty (04 §5.3, choice C9, stage-b.md §9).
 */
@Composable
internal fun CannotOpenScreen(problem: OpenProblem, onTryAgain: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            .padding(HpSpace.XL),
        contentAlignment = Alignment.Center,
    ) {
        CannotOpenCard(info = openProblemText(problem), onTryAgain = onTryAgain)
    }
}

@Composable
private fun CannotOpenCard(info: OpenProblemText, onTryAgain: () -> Unit) {
    val colors = HpTheme.colors
    val cardShape = RoundedCornerShape(HpRadii.R24)
    Column(
        modifier = Modifier
            .widthIn(max = 380.dp)
            .fillMaxWidth()
            .background(color = colors.card, shape = cardShape)
            .border(width = 1.dp, color = colors.line, shape = cardShape)
            .padding(HpSpace.XL),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(HpSpace.M),
    ) {
        HpBrandMark(size = 56.dp)
        BasicText(
            text = stringResource(info.titleResId),
            style = HpType.display(
                sizeSp = TITLE_SP,
                weight = FontWeight.SemiBold,
                color = colors.ink,
                textAlign = TextAlign.Center,
            ),
        )
        BasicText(
            text = stringResource(info.bodyResId),
            style = HpType.body(
                sizeSp = BODY_SP,
                weight = FontWeight.Medium,
                color = colors.muted,
                lineHeightMultiple = BODY_LINE_MULT,
                textAlign = TextAlign.Center,
            ),
        )
        Spacer(modifier = Modifier.height(HpSpace.XS))
        HpPillButton(
            label = stringResource(info.tryAgainResId),
            onClick = onTryAgain,
            primary = true,
            modifier = Modifier.fillMaxWidth(),
        )
        BasicText(
            text = stringResource(R.string.app_cannot_open_code_format, info.code),
            style = HpType.body(
                sizeSp = CODE_SP,
                weight = FontWeight.Medium,
                color = colors.muted,
                textAlign = TextAlign.Center,
            ),
        )
    }
}
