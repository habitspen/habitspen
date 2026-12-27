package com.habitspen.core.ui.download

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSpinner
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.model.groupDigits
import com.habitspen.core.ui.R
import com.habitspen.core.ui.count.rememberCountUp

private val CORNERS = 18.dp
private const val LINE_ALPHA_DARK = 0.36f
private const val LINE_ALPHA_LIGHT = 0.28f
private const val DISC_ALPHA_DARK = 0.16f
private const val DISC_ALPHA_LIGHT = 0.11f

/** What a tab says is arriving. */
public enum class DownloadTitle(
    @param:StringRes internal val words: Int,
) {
    /** Nothing of the account is here yet. */
    DATA(R.string.ui_download_data),

    /** The habits are here; the days before are still coming. */
    HISTORY(R.string.ui_download_history),

    /** The Journal tab's own. */
    JOURNAL(R.string.ui_download_journal),

    /** Stats with nothing to show yet. */
    STATS(R.string.ui_download_stats),
}

/**
 * The card at the top of a tab while an account arrives for the first time (T-19,
 * `HpSyncingBanner`): [title] with how many of its [rows] are here.
 */
@Composable
public fun DownloadBanner(title: DownloadTitle, rows: Int, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(CORNERS)
    val heading = stringResource(title.words)
    val none = stringResource(R.string.ui_download_starting)
    val shown by rememberCountUp(rows)
    val line = if (rows <= 0) none else stringResource(R.string.ui_download_items, groupDigits(shown))
    // A screen reader hears the number that has arrived, not each one counted past.
    val said = if (rows <= 0) none else stringResource(R.string.ui_download_items, groupDigits(rows))
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(color = colors.card, shape = shape)
            .border(
                width = 1.dp,
                color = colors.accent.copy(alpha = if (colors.isDark) LINE_ALPHA_DARK else LINE_ALPHA_LIGHT),
                shape = shape,
            )
            .hpTopHighlight(colors.hairTopHighlight, CORNERS)
            .hpInsideEdge()
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .clearAndSetSemantics {
                contentDescription = "$heading $said"
                liveRegion = LiveRegionMode.Polite
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val disc = colors.accent.copy(alpha = if (colors.isDark) DISC_ALPHA_DARK else DISC_ALPHA_LIGHT)
        Box(modifier = Modifier.size(34.dp).background(disc, CircleShape), contentAlignment = Alignment.Center) {
            HpSpinner(size = 18.dp, strokeWidth = 2.2.dp, color = colors.accent)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                text = heading,
                style = HpType.body(
                    sizeSp = 15f,
                    weight = FontWeight.Bold,
                    color = colors.ink,
                    lineHeightMultiple = 1.2f,
                ),
            )
            BasicText(
                text = line,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.Medium,
                    color = colors.muted,
                    lineHeightMultiple = 1.3f,
                ),
            )
        }
    }
}
