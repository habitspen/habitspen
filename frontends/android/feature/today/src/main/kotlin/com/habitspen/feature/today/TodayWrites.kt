package com.habitspen.feature.today

import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.data.FoldedGroupTab
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.domain.scoring.DayItem
import com.habitspen.core.domain.scoring.isComplete
import com.habitspen.core.model.Entry
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

private const val TICKED = 100

/** Everything Today writes to the store. */
internal class TodayWrites(
    private val store: HabitStore,
    private val session: MutableStateFlow<TodaySession>,
    private val scope: CoroutineScope,
) {
    /** The note that went with the last tick taken back, for Undo. */
    private var cleared: Entry? = null

    /** The write asked for last. The next one waits for it. */
    private var last: Job? = null

    /** Writes what [event] asks for on [day], once the events before it are written: it counts from them. */
    fun run(event: TodayEvent, day: LocalDate, today: LocalDate) {
        val earlier = last
        last = scope.launch {
            earlier?.join()
            val snapshot = (store.state.value as? StoreState.Ready)?.snapshot ?: return@launch
            write(event = event, day = day, today = today, snapshot = snapshot)
        }
    }

    private suspend fun write(event: TodayEvent, day: LocalDate, today: LocalDate, snapshot: Snapshot) {
        when (event) {
            is TodayEvent.Tick -> log(Asked(event.habit, day, today, null, event.celebrate), snapshot)

            is TodayEvent.SetValue ->
                log(Asked(event.habit, day, today, event.value, event.celebrate), snapshot)

            TodayEvent.UndoClear -> undo()

            TodayEvent.FoldCompleted ->
                tell(store.settings.set(DeviceSetting.TodayCompletedFolded(!snapshot.meta.todayCompletedFolded)))

            is TodayEvent.FoldGroup -> tell(
                store.settings.set(
                    DeviceSetting.GroupFolded(
                        groupId = event.group,
                        tab = FoldedGroupTab.TODAY,
                        folded = event.group !in snapshot.meta.todayFoldedGroups,
                    ),
                ),
            )

            is TodayEvent.Arrange -> arrange(snapshot, event.order)

            is TodayEvent.Step -> {
                val tiles = todayTiles(snapshot = snapshot, view = snapshot.dayView(day), day = day, today = today)
                steppedOrder(tiles, event.habit, event.by)?.let { arrange(snapshot, it) }
            }

            is TodayEvent.Resize -> resize(snapshot, event.habit)

            TodayEvent.CameIntoView,
            is TodayEvent.PickDay,
            is TodayEvent.ShowWeek,
            TodayEvent.BackToToday,
            TodayEvent.EnterEditLayout,
            TodayEvent.OpenMenu,
            TodayEvent.LeaveModes,
            is TodayEvent.NoticeShown,
            -> Unit
        }
    }

    private class Asked(
        val habit: HabitId,
        val day: LocalDate,
        val today: LocalDate,
        /** Null switches between done and nothing. */
        val value: Int?,
        val celebrate: Boolean,
    )

    /** Says what [result] calls for: [done]'s notice once saved, or why it wasn't. */
    private fun <T> tell(result: WriteResult<T>, done: (T) -> TodayNotice? = { null }) {
        val notice = when (result) {
            is WriteResult.Saved -> done(result.value)
            is WriteResult.Refused -> TodayNotice.Refused(result.problem)
            is WriteResult.Failed -> TodayNotice.Failed(result.storageFull)
            WriteResult.Gone -> null
        } ?: return
        session.update { it.telling(notice) }
    }

    private suspend fun log(asked: Asked, snapshot: Snapshot) {
        // A day that is still to come only shows what is planned.
        if (asked.day.isAfter(asked.today)) return
        val view = snapshot.dayView(asked.day)
        val item = view.items.firstOrNull { it.habit.id == asked.habit } ?: return
        if (clears(item, asked.value)) {
            clear(item, asked.day)
            return
        }
        val crosses = asked.day == asked.today &&
            asked.celebrate &&
            isComplete(asked.value ?: TICKED) &&
            lastLeft(view) == asked.habit
        // Counted before the write, so the burst starts in the same frame the day turns perfect.
        if (crosses) session.update { it.celebrating(asked.today) }
        tell(store.logEntry(asked.habit, asked.day, asked.value ?: TICKED)) {
            TodayNotice.Celebrated(streak = snapshot.perfectRunBefore(asked.today) + 1).takeIf { crosses }
        }
    }

    /** A second tap on what is logged, or 0%, takes the entry back. */
    private fun clears(item: DayItem, value: Int?): Boolean = when {
        value == null -> isComplete(item.value)
        item.habit.kind == HabitKind.AVOID -> item.value == value
        else -> value <= 0
    }

    private suspend fun clear(item: DayItem, day: LocalDate) {
        if (item.value == null) return
        tell(store.clearEntry(item.habit.id, day)) { entry ->
            entry?.takeIf { it.note.trimWhiteSpace().isNotEmpty() }?.let {
                cleared = it
                TodayNotice.Cleared(item.habit.name)
            }
        }
    }

    private suspend fun undo() {
        val entry = cleared ?: return
        cleared = null
        tell(store.logEntry(entry.habitId, entry.day, entry.value, entry.note))
    }

    private suspend fun arrange(snapshot: Snapshot, visible: List<HabitId>) {
        val (archived, active) = snapshot.habits.partition { it.isArchived }
        val ids = active.map { it.id }
        val order = mergedOrder(active = ids, visible = visible)
        if (order == ids) return
        tell(store.habits.arrange(order + archived.map { it.id }, emptyMap()))
    }

    private suspend fun resize(snapshot: Snapshot, habit: HabitId) {
        val now = snapshot.habits.firstOrNull { it.id == habit } ?: return
        val next = if (now.tileSize == TileSize.WIDE) TileSize.COMPACT else TileSize.WIDE
        tell(store.habits.setTileSize(habit, next))
    }
}
