package com.habitspen.feature.auth.welcome

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.scoring.Counted
import com.habitspen.core.domain.scoring.DayTotals
import com.habitspen.core.domain.scoring.dayTotals
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import java.time.LocalDate

private const val DONE = 100

/** The two habits of the preview on Welcome. They are only in memory. */
internal enum class DemoHabit { WATER, READ }

/**
 * What Welcome shows (stage-b-screens.md §7): whether the app is being set up, and the preview's
 * own day, scored by the real rules.
 */
@Immutable
internal data class WelcomeUiState(
    val today: LocalDate,
    val isStarting: Boolean = false,
    val waterDone: Boolean = true,
    val readDone: Boolean = false,
    /** The person has ticked something, so the demonstration doesn't come back. */
    val isTakenOver: Boolean = false,
) {
    val totals: DayTotals = dayTotals(listOf(counted(waterDone), counted(readDone)))

    fun isDone(habit: DemoHabit): Boolean = when (habit) {
        DemoHabit.WATER -> waterDone
        DemoHabit.READ -> readDone
    }

    /** The person ticked or un-ticked [habit]; from now on the preview is theirs. */
    fun ticked(habit: DemoHabit, on: LocalDate): WelcomeUiState = when (habit) {
        DemoHabit.WATER -> copy(today = on, waterDone = !waterDone, isTakenOver = true)
        DemoHabit.READ -> copy(today = on, readDone = !readDone, isTakenOver = true)
    }

    /** The demonstration ticked *Read 10 pages*, or started over. */
    fun played(readDone: Boolean, on: LocalDate): WelcomeUiState =
        if (isTakenOver) this else copy(today = on, readDone = readDone)

    private fun counted(done: Boolean): Counted =
        Counted(kind = HabitKind.CHECK, importance = Importance.MEDIUM.wire, value = DONE.takeIf { done })
}

internal sealed interface WelcomeEvent {
    /** Welcome came on the screen. */
    data object Shown : WelcomeEvent

    /** **Start without an account**. */
    data object StartWithoutAccount : WelcomeEvent

    /** The person ticked or un-ticked a habit of the preview. */
    data class TickDemo(val habit: DemoHabit) : WelcomeEvent

    /** The demonstration ticked *Read 10 pages*, or started over. */
    data class DemoPlayed(val readDone: Boolean) : WelcomeEvent
}
