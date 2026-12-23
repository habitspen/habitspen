package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconCatalogEntry
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpIconSetSpec
import com.habitspen.core.designsystem.icons.data.habitIconSets
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.IconKey
import kotlinx.coroutines.delay

private const val ICON_GRID_COLUMNS = 6
private const val HELD_BUBBLE_MS = 1_500L

/**
 * Six-column icon picker with [HpIconSetSpec] chips and a 1.5 s long-press name bubble
 * (`HpIconPicker` in `hp_form_parts.dart`, stage-b.md §5).
 */
@Composable
public fun HpIconPicker(
    selected: IconKey,
    automaticIcon: HpIconName,
    onSelect: (IconKey) -> Unit,
    modifier: Modifier = Modifier,
    iconSets: List<HpIconSetSpec> = habitIconSets,
    routineEntries: List<HpIconCatalogEntry>? = null,
) {
    var selectedSetIndex by remember(iconSets) { mutableIntStateOf(0) }
    var heldLabel by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(heldLabel) {
        if (heldLabel != null) {
            delay(HELD_BUBBLE_MS)
            heldLabel = null
        }
    }

    val autoLabel = stringResource(R.string.ds_icon_auto)
    val autoEntry = remember(automaticIcon, autoLabel) {
        HpIconCatalogEntry(key = IconKey.AUTOMATIC, icon = automaticIcon, displayName = autoLabel)
    }
    val visibleEntries: List<HpIconCatalogEntry> = if (routineEntries != null) {
        listOf(autoEntry) + routineEntries
    } else {
        val currentSet = iconSets.getOrNull(selectedSetIndex) ?: iconSets.firstOrNull()
        listOf(autoEntry) + currentSet?.entries.orEmpty()
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.S)) {
        if (routineEntries == null && iconSets.isNotEmpty()) {
            IconSetChipRow(
                iconSets = iconSets,
                selectedIndex = selectedSetIndex,
                onSelect = { selectedSetIndex = it },
            )
        }
        val activeBubble = heldLabel
        if (activeBubble != null) {
            Box(
                modifier = Modifier
                    .background(color = HpColors.ToastBackground, shape = RoundedCornerShape(HpRadii.FULL))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                BasicText(text = activeBubble, style = HpType.caption().copy(color = HpColors.ToastText))
            }
        }
        IconSixColumnGrid(
            entries = visibleEntries,
            selected = selected,
            onSelect = onSelect,
            onLongPressLabel = { heldLabel = it },
        )
    }
}

@Composable
private fun IconSetChipRow(iconSets: List<HpIconSetSpec>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val colors = HpTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(HpSpace.XS),
    ) {
        iconSets.forEachIndexed { idx, iconSet ->
            val picked = idx == selectedIndex
            val shape = RoundedCornerShape(HpRadii.FULL)
            val bg = if (picked) {
                Modifier
                    .background(color = colors.tint, shape = shape)
                    .border(width = 1.dp, color = colors.accent, shape = shape)
            } else {
                Modifier.hpSurface(colors = colors, cornerRadius = HpRadii.FULL)
            }
            Box(
                modifier = Modifier
                    .semantics { this.selected = picked }
                    .hpPress(onClick = { onSelect(idx) }, haptic = HapticTick.LIGHT, minTapSize = 40.dp)
                    .then(bg)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = iconSet.name,
                    maxLines = 1,
                    style = HpType.caption().copy(color = if (picked) colors.accentText else colors.muted),
                )
            }
        }
    }
}

@Composable
private fun IconSixColumnGrid(
    entries: List<HpIconCatalogEntry>,
    selected: IconKey,
    onSelect: (IconKey) -> Unit,
    onLongPressLabel: (String) -> Unit,
) {
    val rows = entries.chunked(ICON_GRID_COLUMNS)
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.XS)) {
        for (row in rows) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HpSpace.XS)) {
                for (entry in row) {
                    IconPickerCell(
                        entry = entry,
                        isSelected = entry.key == selected,
                        onSelect = { onSelect(entry.key) },
                        onLongPress = { onLongPressLabel(entry.displayName) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(ICON_GRID_COLUMNS - row.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// Reason: combinedClickable is the standard Compose foundation modifier for tap + long-press on icon cells.
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IconPickerCell(
    entry: HpIconCatalogEntry,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val haptics = HpTheme.haptics
    val shape = RoundedCornerShape(HpRadii.R14)
    val bg = if (isSelected) {
        Modifier
            .background(color = colors.tint, shape = shape)
            .border(width = 1.5.dp, color = colors.accent, shape = shape)
    } else {
        Modifier.hpSurface(colors = colors, cornerRadius = HpRadii.R14)
    }
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics {
                contentDescription = entry.displayName
                selected = isSelected
                role = Role.RadioButton
            }
            .then(bg)
            .combinedClickable(
                onClick = {
                    haptics.tick(HapticTick.LIGHT)
                    onSelect()
                },
                onLongClick = {
                    haptics.tick(HapticTick.LIGHT)
                    onLongPress()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = entry.icon,
            size = 20.dp,
            active = isSelected,
            tint = if (isSelected) colors.accentText else colors.ink,
            accent = colors.accent,
        )
    }
}
