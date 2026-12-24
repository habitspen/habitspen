package com.habitspen.app

import androidx.navigation3.runtime.NavKey
import com.habitspen.feature.journal.navigation.JournalWriterKey
import com.habitspen.feature.stats.navigation.BackTo
import com.habitspen.feature.stats.navigation.HabitPageKey
import com.habitspen.feature.tiles.navigation.HabitEditorKey
import com.habitspen.feature.tiles.navigation.RoutineEditorKey
import com.habitspen.feature.tiles.navigation.TilesLinks
import com.habitspen.feature.today.navigation.TodayLinks

/** Where Today leads. */
internal fun todayLinks(
    open: (NavKey) -> Unit,
    onEvent: (AppEvent) -> Unit,
    onMode: ((() -> Unit)?) -> Unit,
): TodayLinks = TodayLinks(
    onNewHabit = { open(HabitEditorKey()) },
    onNewRoutine = { open(RoutineEditorKey()) },
    onEditRoutine = { open(RoutineEditorKey(it)) },
    onOpenHabit = { open(HabitPageKey(it, BackTo.TODAY)) },
    onWrite = { open(JournalWriterKey(day = it.toString())) },
    onMessage = { onEvent(AppEvent.TodaySaid(it)) },
    onMode = onMode,
)

/** Where the Tiles tab leads. */
internal fun tilesLinks(
    open: (NavKey) -> Unit,
    onEvent: (AppEvent) -> Unit,
    onMode: ((() -> Unit)?) -> Unit,
): TilesLinks = TilesLinks(
    onNewHabit = { open(HabitEditorKey()) },
    onNewRoutine = { open(RoutineEditorKey()) },
    onEditHabit = { open(HabitEditorKey(it)) },
    onEditRoutine = { open(RoutineEditorKey(it)) },
    onOpenHistory = { open(HabitPageKey(it, BackTo.TILES)) },
    onMessage = { onEvent(AppEvent.TilesSaid(it)) },
    onMode = onMode,
)
