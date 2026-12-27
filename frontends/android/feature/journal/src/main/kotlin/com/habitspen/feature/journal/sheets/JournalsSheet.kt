package com.habitspen.feature.journal.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpRaisedButton
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpRaised
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.JournalId
import com.habitspen.feature.journal.R
import com.habitspen.feature.journal.tab.JournalChoice

/** The journal sheets' padding. */
internal fun Modifier.sheetPadding(): Modifier =
    padding(start = HpSpace.TAB_PADDING, top = HpSpace.M, end = HpSpace.TAB_PADDING, bottom = 22.dp)

/** A sheet's title, with its buttons at the right; they move below it when text is large. */
@Composable
internal fun SheetTitleRow(title: String, modifier: Modifier = Modifier, actions: @Composable () -> Unit) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = HpType.display(sizeSp = 22f, weight = FontWeight.SemiBold, color = HpTheme.colors.ink),
        )
        actions()
    }
}

/** All journals and each journal, with how many entries it holds, and **New journal**. */
@Composable
internal fun JournalsSheetContent(
    choices: List<JournalChoice>,
    onPick: (JournalId?) -> Unit,
    onEdit: (JournalId) -> Unit,
    onNew: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).sheetPadding(),
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        SheetTitleRow(title = stringResource(R.string.journal_journals), modifier = Modifier.padding(bottom = 6.dp)) {
            NewJournalButton(onNew)
        }
        for (choice in choices) {
            ChoiceRow(choice = choice, onPick = { onPick(choice.id) }, onEdit = choice.id?.let { { onEdit(it) } })
        }
    }
}

@Composable
private fun NewJournalButton(onClick: () -> Unit) {
    HpRaisedButton(onClick = onClick) {
        HpIcon(icon = HpUiIcons.PLUS, size = 16.dp)
        BasicText(
            text = stringResource(R.string.journal_new_journal),
            style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = HpTheme.colors.ink),
        )
    }
}

/** One journal: a tap picks it, the pen at its right edits it. */
@Composable
private fun ChoiceRow(choice: JournalChoice, onPick: () -> Unit, onEdit: (() -> Unit)?) {
    val colors = HpTheme.colors
    val name = if (choice.id == null) stringResource(R.string.journal_all) else choice.name
    val spoken = pluralStringResource(id = R.plurals.journal_row_spoken, count = choice.count, name, choice.count)
    val ground = if (choice.selected) {
        Modifier.hpRaised(colors = colors, cornerRadius = HpRadii.R20)
    } else {
        Modifier.hpSurface(colors = colors, cornerRadius = HpRadii.R20, color = colors.card)
    }
    Row(
        modifier = Modifier.fillMaxWidth().then(ground).hpInsideEdge().defaultMinSize(minHeight = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {
                    contentDescription = spoken
                    selected = choice.selected
                }
                .hpPress(onClick = onPick)
                .padding(horizontal = HpSpace.L, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val color = choice.color
            if (color != null) {
                val dot = HabitColors.forPalette(color, colors.isDark).color
                androidx.compose.foundation.layout.Box(Modifier.size(12.dp).background(dot, CircleShape))
                Spacer(Modifier.width(HpSpace.M))
            }
            BasicText(
                text = name,
                modifier = Modifier.weight(1f),
                style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.ink).forName(name),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(HpSpace.S))
            BasicText(
                text = choice.count.toString(),
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.muted, tabular = true),
            )
            if (choice.selected) {
                Spacer(Modifier.width(HpSpace.S))
                HpIcon(icon = HpUiIcons.CHECK, size = 18.dp, tint = colors.accent)
            }
        }
        if (onEdit != null) EditButton(name = name, onClick = onEdit)
    }
}

@Composable
private fun EditButton(name: String, onClick: () -> Unit) {
    val label = stringResource(R.string.journal_edit_named, name)
    Box(
        modifier = Modifier
            .semantics { contentDescription = label }
            .hpPress(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = HpUiIcons.PEN,
            modifier = Modifier.padding(start = HpSpace.XS, end = HpSpace.M),
            size = 18.dp,
            tint = HpTheme.colors.muted,
        )
    }
}
