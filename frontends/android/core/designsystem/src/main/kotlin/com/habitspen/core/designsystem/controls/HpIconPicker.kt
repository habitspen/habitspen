package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconCatalogEntry
import com.habitspen.core.designsystem.icons.HpIconSetSpec
import com.habitspen.core.designsystem.icons.data.habitIconSets
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.model.IconKey
import kotlinx.coroutines.delay

private val ICON_CELL = 48.dp
private val ICON_ROW_GAP = 10.dp
private const val ICON_GRID_COLUMNS = 6
private const val HELD_BUBBLE_MS = 1_500L
private const val GROUP_GLIDE_MS = 200
private val PICKER_ICON_SIZE = 22.dp

/**
 * Six-column icon picker with [HpIconSetSpec] chips and a 1.5 s long-press name bubble
 * (`HpIconPicker` in `hp_form_parts.dart`, stage-b.md §5). It opens on the set holding [selected]
 * and names the picked icon beside [title].
 *
 * The habit editor passes the icon the habit shows as [selected], so an automatic one appears
 * picked. The routine editor passes its flat [routineEntries] and [lead], its "Auto" choice.
 */
// Reason: the picker's choices, colour and label are one public contract.
@Suppress("LongParameterList")
@Composable
public fun HpIconPicker(
    selected: IconKey,
    onSelect: (IconKey) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    selectedColor: Color = HpTheme.colors.accent,
    iconSets: List<HpIconSetSpec> = habitIconSets,
    routineEntries: List<HpIconCatalogEntry>? = null,
    lead: HpIconCatalogEntry? = null,
    horizontalPadding: Dp = 0.dp,
) {
    val sets = if (routineEntries == null) iconSets else emptyList()
    var openSet by remember(sets) { mutableIntStateOf(setHolding(sets, selected)) }
    var heldLabel by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(heldLabel) {
        if (heldLabel != null) {
            delay(HELD_BUBBLE_MS)
            heldLabel = null
        }
    }
    val choices = routineEntries ?: sets.getOrNull(openSet)?.entries.orEmpty()
    val visible = listOfNotNull(lead) + choices
    val picked = (listOfNotNull(lead) + (routineEntries ?: sets.flatMap { it.entries }))
        .firstOrNull { it.key == selected }

    val side = Modifier.padding(horizontal = horizontalPadding)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.M)) {
        HpFieldHeader(title = title, trailing = picked?.displayName, modifier = side)
        if (sets.size > 1) {
            // The sets scroll from edge to edge; only their first and last keep the side margin.
            IconSetChipRow(
                sidePadding = horizontalPadding,
                iconSets = sets,
                openIndex = openSet,
                selected = selected,
                dotColor = selectedColor,
                onOpen = { openSet = it },
            )
        }
        val activeBubble = heldLabel
        if (activeBubble != null) {
            Box(
                modifier = side
                    .background(color = HpColors.ToastBackground, shape = RoundedCornerShape(HpRadii.FULL))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                BasicText(text = activeBubble, style = HpType.caption().copy(color = HpColors.ToastText))
            }
        }
        IconSixColumnGrid(
            entries = visible,
            selected = selected,
            selectedColor = selectedColor,
            onSelect = onSelect,
            onLongPressLabel = { heldLabel = it },
            modifier = side,
        )
    }
}

private fun setHolding(sets: List<HpIconSetSpec>, key: IconKey): Int =
    sets.indexOfFirst { set -> set.entries.any { it.key == key } }.coerceAtLeast(0)

// Reason: private chip row forwards the picker's state without a holder object.
@Suppress("LongParameterList")
@Composable
private fun IconSetChipRow(
    iconSets: List<HpIconSetSpec>,
    openIndex: Int,
    selected: IconKey,
    dotColor: Color,
    onOpen: (Int) -> Unit,
    sidePadding: Dp,
) {
    val state = rememberLazyListState()
    val glideMillis = HpTheme.motion.durationMillis(GROUP_GLIDE_MS)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(openIndex) {
        state.centre(index = openIndex, millis = if (shown) glideMillis else 0)
        shown = true
    }
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = sidePadding),
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        itemsIndexed(iconSets, key = { _, set -> set.name }) { index, set ->
            IconSetChip(
                name = set.name,
                open = index == openIndex,
                holdsPick = set.entries.any { it.key == selected },
                dotColor = dotColor,
                onClick = { onOpen(index) },
            )
        }
    }
}

/** Brings the open set to the middle of the row, or as near as the row's ends let it. */
private suspend fun LazyListState.centre(index: Int, millis: Int) {
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) scrollToItem(index)
    val layout = layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val off = item.offset + item.size / 2f - (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
    animateScrollBy(off, tween(durationMillis = millis, easing = HpEasing.EaseSlide))
}

// Reason: private chip forwards its few visual states without a holder object.
@Suppress("LongParameterList")
@Composable
private fun IconSetChip(name: String, open: Boolean, holdsPick: Boolean, dotColor: Color, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val description = stringResource(R.string.ds_icon_set, name)
    val shape = RoundedCornerShape(HpRadii.R20)
    Row(
        modifier = Modifier
            .semantics {
                contentDescription = description
                selected = open
            }
            .hpPress(onClick = onClick, minTapSize = 40.dp)
            .height(40.dp)
            .background(color = if (open) colors.reverse else colors.card, shape = shape)
            .border(width = 1.dp, color = if (open) Color.Transparent else colors.hairBorder, shape = shape)
            .hpInsideEdge()
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BasicText(
            text = name,
            maxLines = 1,
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.Bold,
                color = if (open) colors.reverseInk else colors.ink,
            ),
        )
        if (holdsPick && !open) {
            Box(modifier = Modifier.size(6.dp).background(color = dotColor, shape = CircleShape))
        }
    }
}

@Composable
private fun IconSixColumnGrid(
    entries: List<HpIconCatalogEntry>,
    selected: IconKey,
    selectedColor: Color,
    onSelect: (IconKey) -> Unit,
    onLongPressLabel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = entries.chunked(ICON_GRID_COLUMNS)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ICON_ROW_GAP)) {
        for (row in rows) {
            Row(modifier = Modifier.fillMaxWidth()) {
                for (entry in row) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        IconPickerCell(
                            entry = entry,
                            isSelected = entry.key == selected,
                            selectedColor = selectedColor,
                            onSelect = { onSelect(entry.key) },
                            onLongPress = { onLongPressLabel(entry.displayName) },
                            modifier = Modifier.size(ICON_CELL),
                        )
                    }
                }
                repeat(ICON_GRID_COLUMNS - row.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// Reason: the private cell forwards the picker's state without a holder object.
@Suppress("LongParameterList")
// Reason: combinedClickable is Compose foundation's own tap and long-press modifier.
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IconPickerCell(
    entry: HpIconCatalogEntry,
    isSelected: Boolean,
    selectedColor: Color,
    onSelect: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val haptics = HpTheme.haptics
    val shape = RoundedCornerShape(HpRadii.R16)
    val bg = if (isSelected) {
        Modifier.background(color = selectedColor, shape = shape)
    } else {
        Modifier
            .background(color = colors.card, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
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
                onClick = onSelect,
                onLongClick = {
                    haptics.tick(HapticTick.LIGHT)
                    onLongPress()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = entry.icon,
            size = PICKER_ICON_SIZE,
            active = isSelected,
            tint = if (isSelected) colors.switchKnob else colors.ink,
            accent = if (isSelected) colors.switchKnob else colors.accent,
        )
    }
}
