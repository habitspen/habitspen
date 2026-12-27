package com.habitspen.feature.stats.mood

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.groupDigits
import com.habitspen.core.ui.journal.MoodChip
import com.habitspen.core.ui.journal.MoodChipPlace
import com.habitspen.core.ui.journal.moodLook
import com.habitspen.feature.stats.R
import com.habitspen.feature.stats.figures.MoodRow
import com.habitspen.feature.stats.figures.MoodSummary
import com.habitspen.feature.stats.page.CARD_RADIUS

/** **Mood & Journal** (S-05): how often each mood was written, and how those days went. */
@Composable
internal fun MoodCard(summary: MoodSummary, days: Int, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val spoken = if (summary.tagged == 0) {
        stringResource(R.string.stats_mood_spoken_none, days)
    } else {
        stringResource(
            R.string.stats_mood_spoken,
            days,
            pluralStringResource(
                id = R.plurals.stats_mood_tagged,
                count = summary.tagged,
                groupDigits(summary.tagged),
            ),
            pluralStringResource(
                id = R.plurals.stats_mood_journal,
                count = summary.entries,
                groupDigits(summary.entries),
            ),
        )
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = spoken }
            .hpSurface(colors, CARD_RADIUS, colors.card)
            .hpInsideEdge()
            .padding(start = HpSpace.L, end = HpSpace.L, top = 18.dp, bottom = HpSpace.L),
    ) {
        BasicText(
            text = stringResource(R.string.stats_mood_title, days),
            style = HpType.heading(sizeSp = 20f, color = colors.ink, letterSpacingSp = -0.3f),
        )
        BasicText(
            text = stringResource(R.string.stats_mood_line),
            style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.4f),
            modifier = Modifier.padding(top = HpSpace.XS, bottom = HpSpace.M),
        )
        if (summary.tagged == 0) {
            BasicText(
                text = stringResource(R.string.stats_mood_none),
                style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.4f),
            )
        } else {
            val most = summary.rows.maxOf { it.entries }
            summary.rows.forEachIndexed { index, row ->
                if (index > 0) {
                    Box(Modifier.padding(vertical = 9.5.dp).fillMaxWidth().height(1.dp).background(colors.line))
                }
                MoodLine(row, most)
            }
        }
    }
}

// Reason: FlowRow moves the average under the chip when the text is large.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoodLine(row: MoodRow, most: Int) {
    val colors = HpTheme.colors
    val average = row.average?.let { stringResource(R.string.stats_mood_average, it) }
        ?: stringResource(R.string.stats_mood_no_average)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MoodChip(row.mood, place = MoodChipPlace.STATS)
            BasicText(
                text = pluralStringResource(
                    id = R.plurals.stats_mood_entries,
                    count = row.entries,
                    groupDigits(row.entries),
                ),
                style = HpType.body(sizeSp = 14f, color = colors.muted),
                modifier = Modifier.padding(start = HpSpace.S),
            )
        }
        BasicText(
            text = average,
            style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = colors.ink, tabular = true),
        )
    }
    val bar = moodLook(row.mood, colors.isDark).bar
    val fraction = if (most == 0) 0f else row.entries / most.toFloat()
    val track = colors.line
    Box(
        Modifier.padding(top = HpSpace.S).fillMaxWidth().height(8.dp).drawBehind {
            val corner = CornerRadius(size.height / 2)
            drawRoundRect(color = track, cornerRadius = corner)
            if (fraction > 0f) {
                drawRoundRect(
                    color = bar,
                    size = Size(width = size.width * fraction, height = size.height),
                    cornerRadius = corner,
                )
            }
        },
    )
}
