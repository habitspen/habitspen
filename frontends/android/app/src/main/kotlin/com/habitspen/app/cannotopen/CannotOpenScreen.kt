package com.habitspen.app.cannotopen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.app.R
import com.habitspen.core.database.OpenProblem

private const val LIGHT_BACKGROUND_ARGB = 0xFFF4F5F7
private const val PRIMARY_TEXT_ARGB = 0xFF18181B
private const val SECONDARY_TEXT_ARGB = 0xFF52525B
private const val ORANGE_ACCENT_ARGB = 0xFFEA580C

private const val SCREEN_PADDING_DP = 24
private const val ITEM_SPACING_DP = 14
private const val BUTTON_CORNER_DP = 12
private const val BUTTON_HORIZONTAL_DP = 24
private const val BUTTON_VERTICAL_DP = 14
private const val TITLE_SP = 22
private const val BODY_SP = 16
private const val BODY_LINE_SP = 22
private const val BUTTON_SP = 16
private const val CODE_SP = 14

/**
 * Shown when `habits.db` cannot be opened. Uses Light, Orange, and the phone's text size because
 * `meta` cannot be read; never offers to wipe or start empty (04 §5.3, choice C9).
 */
@Composable
internal fun CannotOpenScreen(problem: OpenProblem, onTryAgain: () -> Unit, modifier: Modifier = Modifier) {
    val info = openProblemText(problem)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(LIGHT_BACKGROUND_ARGB))
            .safeDrawingPadding()
            .padding(SCREEN_PADDING_DP.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ITEM_SPACING_DP.dp),
        ) {
            BasicText(
                text = stringResource(info.titleResId),
                style = TextStyle(
                    color = Color(PRIMARY_TEXT_ARGB),
                    fontSize = TITLE_SP.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                ),
            )
            BasicText(
                text = stringResource(info.bodyResId),
                style = TextStyle(
                    color = Color(SECONDARY_TEXT_ARGB),
                    fontSize = BODY_SP.sp,
                    lineHeight = BODY_LINE_SP.sp,
                    textAlign = TextAlign.Center,
                ),
            )
            Spacer(modifier = Modifier.height(ITEM_SPACING_DP.dp))
            TryAgainButton(
                label = stringResource(info.tryAgainResId),
                onClick = onTryAgain,
            )
            BasicText(
                text = stringResource(R.string.app_cannot_open_code_format, info.code),
                style = TextStyle(
                    color = Color(SECONDARY_TEXT_ARGB),
                    fontSize = CODE_SP.sp,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
}

@Composable
private fun TryAgainButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(BUTTON_CORNER_DP.dp))
            .background(Color(ORANGE_ACCENT_ARGB))
            .clickable(onClick = onClick)
            .padding(horizontal = BUTTON_HORIZONTAL_DP.dp, vertical = BUTTON_VERTICAL_DP.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                color = Color.White,
                fontSize = BUTTON_SP.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        )
    }
}
