package com.habitspen.feature.today

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.domain.scoring.isComplete
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.ui.tile.HabitTileState

/** Logs a habit from its Tile or its row in a Routine card, and answers the finger at once. */
internal class TodayLogging(
    private val state: State<TodayUiState>,
    private val send: State<(TodayEvent) -> Unit>,
    private val haptics: State<HpHaptics>,
    private val mayCelebrate: State<Boolean>,
) {
    fun tick(habit: HabitId) {
        answer(habit) { tile -> !tile.complete }
        send.value(TodayEvent.Tick(habit = habit, celebrate = mayCelebrate.value))
    }

    fun setValue(habit: HabitId, value: Int) {
        val slips = value == 0 && state.value.grid.tiles.any {
            it.id == habit && it.tile.kind == HabitKind.AVOID && it.tile.value != 0
        }
        answer(habit, slips = slips) { isComplete(value) }
        send.value(TodayEvent.SetValue(habit = habit, value = value, celebrate = mayCelebrate.value))
    }

    /** A light tick; a firmer one for a Slip, and the strongest when this makes the day perfect. */
    private fun answer(habit: HabitId, slips: Boolean = false, completes: (HabitTileState) -> Boolean) {
        val now = state.value
        val tile = now.grid.tiles.firstOrNull { it.id == habit }?.tile ?: return
        haptics.value.tick(
            when {
                mayCelebrate.value && now.lastLeft == habit && completes(tile) -> HapticTick.HEAVY
                slips -> HapticTick.MEDIUM
                else -> HapticTick.LIGHT
            },
        )
    }
}

@Composable
internal fun rememberLogging(state: TodayUiState, onEvent: (TodayEvent) -> Unit): TodayLogging {
    val latest = rememberUpdatedState(state)
    val send = rememberUpdatedState(onEvent)
    val haptics = rememberUpdatedState(HpTheme.haptics)
    val mayCelebrate = rememberUpdatedState(HpTheme.celebrations && HpTheme.motion.isFull)
    return remember { TodayLogging(state = latest, send = send, haptics = haptics, mayCelebrate = mayCelebrate) }
}
