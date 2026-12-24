package com.habitspen.feature.stats.habit

import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.WeekdayMask
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

internal data class RoutineChip(val id: RoutineId, val name: String, val color: ColorKey)

internal data class HabitHeader(
    val name: String,
    val kind: HabitKind,
    val color: ColorKey,
    val icon: IconKey,
    val description: String,
    val weekdays: WeekdayMask,
    val importance: Importance,
    val reminder: LocalTime?,
    val since: LocalDate,
    val archivedOn: LocalDate?,
    val routines: List<RoutineChip>,
)

/** [month] is the 30-day completion, or for a percentage habit the 30-day average; null shows *"—"*. */
internal data class HabitFigures(val current: Int, val best: Int, val month: Int?, val total: Int)

internal data class HabitCalendarState(
    val shown: YearMonth,
    val first: YearMonth,
    val last: YearMonth,
    /** The shown month and its neighbours, for the swipe. */
    val months: List<HabitMonth>,
    val picked: HabitDay?,
    val today: LocalDate,
)

/** The percentages of the last 7, 30 and 90 days; null is *"Not due"*. */
internal data class HabitCompletion(val week: Int?, val month: Int?, val quarter: Int?)

internal data class HabitNote(val day: LocalDate, val value: Int, val text: String)

/** What happened, to be said once in a toast. */
internal sealed interface HabitMessage {
    data class Restored(val name: String) : HabitMessage

    data class Refused(val problem: WriteProblem) : HabitMessage

    data object NoteSaved : HabitMessage

    data object NoteRemoved : HabitMessage

    data class NotSaved(val isStorageFull: Boolean) : HabitMessage
}

internal sealed interface HabitPageUiState {
    data object Reading : HabitPageUiState

    data object Deleted : HabitPageUiState

    data class Shown(
        val header: HabitHeader,
        val figures: HabitFigures,
        val calendar: HabitCalendarState,
        val completion: HabitCompletion,
        val notes: List<HabitNote>,
        val entries: List<JournalEntry>,
        /** The note being typed for the picked day, or null when the field is closed. */
        val draft: String?,
        /** True once the page has slid far enough for the calendar and cards to be built. */
        val hasArrived: Boolean,
        val message: HabitMessage?,
    ) : HabitPageUiState
}

internal sealed interface HabitPageEvent {
    data class ShowMonth(val month: YearMonth) : HabitPageEvent

    /** A second tap on the picked day lets go of it. */
    data class PickDay(val day: LocalDate) : HabitPageEvent

    /** Picks [day] and shows its month: a note opens its day here. */
    data class ShowDay(val day: LocalDate) : HabitPageEvent

    data object EditNote : HabitPageEvent

    data class TypeNote(val text: String) : HabitPageEvent

    data object SaveNote : HabitPageEvent

    data object CancelNote : HabitPageEvent

    data object Restore : HabitPageEvent

    data object PageArrived : HabitPageEvent

    data object MessageShown : HabitPageEvent
}
