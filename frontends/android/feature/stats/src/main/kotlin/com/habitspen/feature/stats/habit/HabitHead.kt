package com.habitspen.feature.stats.habit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpRaisedButton
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.icons.resolveHabitIcon
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.dayMonthYearLong
import com.habitspen.core.ui.clockText
import com.habitspen.core.ui.daysText
import com.habitspen.core.ui.logLabel
import com.habitspen.core.ui.weightLabel
import com.habitspen.feature.stats.R
import com.habitspen.feature.stats.page.TILE_RADIUS
import java.time.LocalDate

private val BADGE = 56.dp
private val CHIP_RADIUS = 16.dp
private val CHIP_HEIGHT = 32.dp
private const val BADGE_FILL = 0.16f
private const val ICON_FILL = 0.24f

/** The habit's badge, name, what it is, its Routines and, when archived, the way back (H-01). */
@Composable
internal fun HabitHead(header: HabitHeader, onRestore: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(top = 18.dp, bottom = HpSpace.XL),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // The badge and the name share a line, as they do in today's app.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Badge(header)
            Name(header.name, Modifier.weight(1f))
        }
        if (header.description.isNotEmpty()) {
            BasicText(
                text = header.description,
                style = HpType.body(sizeSp = 16f, color = colors.muted, lineHeightMultiple = 1.45f)
                    .forName(header.description),
            )
        }
        BasicText(
            text = metaLine(header),
            style = HpType.body(
                sizeSp = 15f,
                weight = FontWeight.SemiBold,
                color = colors.muted,
                lineHeightMultiple = 1.4f,
            ),
        )
        if (header.routines.isNotEmpty()) Chips(header.routines)
        header.archivedOn?.let { Archived(name = header.name, archivedOn = it, onRestore = onRestore) }
    }
}

/** When it was put away, and the way back. */
@Composable
private fun Archived(name: String, archivedOn: LocalDate, onRestore: () -> Unit) {
    val colors = HpTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = HpSpace.XS)
            .hpSurface(colors, TILE_RADIUS, colors.card)
            .hpInsideEdge()
            .padding(start = HpSpace.L, end = HpSpace.M, top = HpSpace.M, bottom = HpSpace.M),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HpIcon(icon = HpUiIcons.ARCHIVE, size = 20.dp, tint = colors.muted)
        BasicText(
            text = stringResource(R.string.habit_archived, dayMonthYearLong(archivedOn)),
            style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.ink),
            modifier = Modifier.weight(1f),
        )
        val spoken = stringResource(R.string.habit_restore_spoken, name)
        HpRaisedButton(
            onClick = onRestore,
            modifier = Modifier.semantics { contentDescription = spoken },
            contentPadding = PaddingValues(start = 17.dp, top = 6.dp, end = 15.dp, bottom = 6.dp),
        ) {
            BasicText(
                text = stringResource(R.string.habit_restore),
                modifier = Modifier.clearAndSetSemantics {},
                style = HpType.body(
                    sizeSp = 15f,
                    weight = FontWeight.SemiBold,
                    color = colors.onSurfaceStrong,
                    lineHeightMultiple = 1.1f,
                ),
            )
        }
    }
}

@Composable
private fun Badge(header: HabitHeader) {
    val color = HabitColors.forHabit(header.color, HpTheme.colors.isDark).color
    Box(
        modifier = Modifier
            .size(BADGE)
            .background(color.copy(alpha = BADGE_FILL), RoundedCornerShape(18.dp))
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = resolveHabitIcon(icon = header.icon, kind = header.kind, color = header.color),
            size = 28.dp,
            active = true,
            tint = color,
            fillColor = color.copy(alpha = ICON_FILL),
            accent = color,
        )
    }
}

private const val FULL_STOP = "."

/** The name with an accent full stop, as page titles have. */
@Composable
private fun Name(name: String, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val words = buildAnnotatedString {
        append(name)
        withStyle(SpanStyle(color = colors.accent)) { append(FULL_STOP) }
    }
    BasicText(
        text = words,
        style = HpType.display(
            sizeSp = 36f,
            color = colors.ink,
            letterSpacingSp = -1.1f,
            lineHeightMultiple = 1.04f,
        ).forName(name),
        modifier = modifier.semantics {
            heading()
            contentDescription = name
        },
    )
}

/** *"Every day · Check-off · High importance · Reminder 07:30 · Since 25 November 2026"*. */
@Composable
private fun metaLine(header: HabitHeader): String {
    val reminder = header.reminder?.let { stringResource(R.string.habit_reminder, clockText(it)) }
    return listOfNotNull(
        daysText(header.weekdays),
        logLabel(header.kind),
        stringResource(R.string.habit_importance, weightLabel(header.importance)),
        reminder,
        stringResource(R.string.habit_since, dayMonthYearLong(header.since)),
    ).joinToString(" · ")
}

@Composable
private fun Chips(routines: List<RoutineChip>) {
    val colors = HpTheme.colors
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        for (routine in routines) {
            Row(
                modifier = Modifier
                    .hpSurface(colors, CHIP_RADIUS, colors.card)
                    .heightIn(min = CHIP_HEIGHT)
                    .hpInsideEdge()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                val color = HabitColors.forRoutine(routine.color, colors.isDark).color
                Box(Modifier.size(7.dp).background(color, CircleShape))
                BasicText(
                    text = routine.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.ink)
                        .forName(routine.name),
                )
            }
        }
    }
}
