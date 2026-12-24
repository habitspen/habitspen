package com.habitspen.feature.tiles.tab

import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.data.FoldedGroupTab
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.domain.groups.ReorderLine
import com.habitspen.core.domain.groups.ReorderResult
import com.habitspen.core.domain.groups.movedGroupIds
import com.habitspen.core.domain.groups.reorderLines
import com.habitspen.core.domain.groups.reorderResult
import com.habitspen.core.domain.routine.isFinished
import com.habitspen.core.model.Entry
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** The value of a habit ticked on the timeline. */
private const val TICKED = 100

/** Everything the Tiles tab writes to the store. */
internal class TilesWrites(
    private val store: HabitStore,
    private val session: MutableStateFlow<TilesSession>,
    private val scope: CoroutineScope,
) {
    /** The note that went with the last tick taken back, for Undo. */
    private var cleared: Entry? = null

    /** The write asked for last. The next one waits for it. */
    private var last: Job? = null

    /**
     * Writes what [event] asks for, once the events before it are written, so it counts from what they
     * did; [before] is the tab, and [today] the day, as they were when it happened.
     */
    fun run(event: TilesEvent, before: TilesSession, today: LocalDate) {
        val earlier = last
        last = scope.launch {
            earlier?.join()
            val snapshot = (store.state.value as? StoreState.Ready)?.snapshot ?: return@launch
            write(event = event, before = before, today = today, snapshot = snapshot)
        }
    }

    private suspend fun write(event: TilesEvent, before: TilesSession, today: LocalDate, snapshot: Snapshot) {
        when (event) {
            is TilesEvent.Fold -> fold(snapshot, event.group, event.group !in snapshot.meta.tilesFoldedGroups)

            is TilesEvent.Restore -> restore(event.habit)

            is TilesEvent.MoveTo -> move(snapshot, before.activeSelection(snapshot), event.group)

            is TilesEvent.CreateGroup -> create(before.activeSelection(snapshot), event.name)

            is TilesEvent.RenameGroup -> before.editedGroup()?.let {
                tell(store.groups.rename(it, event.name)) { null }
            }

            TilesEvent.DeleteGroup -> before.editedGroup()?.let { id ->
                tell(store.groups.delete(id)) { TilesNotice.GroupDeleted(it.name) }
            }

            is TilesEvent.DropRow -> moveRow(snapshot, event.key) { event.to }

            is TilesEvent.StepHabit -> moveRow(snapshot, habitKey(event.habit)) { it + event.by }

            is TilesEvent.StepGroup -> movedGroupIds(snapshot.groups, event.group, event.by)?.let {
                tell(store.groups.reorder(it)) { null }
            }

            is TilesEvent.Tick -> tick(snapshot = snapshot, habit = event.habit, today = today)

            TilesEvent.UndoClear -> undo()

            TilesEvent.CameIntoView,
            is TilesEvent.Show,
            TilesEvent.ToggleGrouping,
            TilesEvent.ToggleReorder,
            TilesEvent.LeaveModes,
            is TilesEvent.Select,
            TilesEvent.ToggleArchived,
            TilesEvent.AskMove,
            TilesEvent.AskNewGroup,
            is TilesEvent.EditGroup,
            TilesEvent.AskDeleteGroup,
            TilesEvent.KeepGroup,
            TilesEvent.CloseSheet,
            is TilesEvent.NoticeShown,
            -> Unit
        }
    }

    private fun TilesSession.editedGroup(): GroupId? = (sheet as? SheetRequest.EditGroup)?.group

    /** Says what [result] calls for: [done]'s notice once saved, or why it wasn't. */
    private fun <T> tell(result: WriteResult<T>, done: (T) -> TilesNotice?) {
        val notice = when (result) {
            is WriteResult.Saved -> done(result.value)
            is WriteResult.Refused -> TilesNotice.Refused(result.problem)
            is WriteResult.Failed -> TilesNotice.Failed(result.storageFull)
            WriteResult.Gone -> null
        } ?: return
        session.update { it.telling(notice) }
    }

    private suspend fun fold(snapshot: Snapshot, group: GroupId, folded: Boolean) {
        if (snapshot.groups.none { it.id == group }) return
        val setting = DeviceSetting.GroupFolded(groupId = group, tab = FoldedGroupTab.TILES, folded = folded)
        tell(store.settings.set(setting)) { null }
    }

    private suspend fun restore(habit: HabitId) {
        tell(store.habits.restore(habit)) { TilesNotice.Restored(it.name) }
    }

    private suspend fun move(snapshot: Snapshot, habits: Set<HabitId>, group: GroupId?) {
        if (habits.isEmpty()) return
        val name = snapshot.groups.firstOrNull { it.id == group }?.name
        tell(store.groups.move(habits, group)) { moved(habits.size, name) }
        // A closed group opens, so the habits just moved stay in sight.
        if (group != null && group in snapshot.meta.tilesFoldedGroups) fold(snapshot, group, folded = false)
    }

    private suspend fun create(habits: Set<HabitId>, name: String) {
        if (habits.isEmpty()) return
        tell(store.groups.add(name, habits)) { moved(habits.size, it.name) }
    }

    private fun moved(count: Int, group: String?): TilesNotice {
        session.update { it.copy(selected = emptySet()) }
        return TilesNotice.Moved(count = count, group = group)
    }

    /** Moves the row named [key] from where it stands now to the number [to] makes of that. */
    private suspend fun moveRow(snapshot: Snapshot, key: String, to: (Int) -> Int) {
        val (archived, active) = snapshot.habits.partition { it.isArchived }
        val lines = reorderLines(active, snapshot.groups)
        val from = lines.indexOfFirst { it.key == key }
        when (val result = reorderResult(lines = lines, from = from, to = to(from))) {
            null -> Unit

            is ReorderResult.Groups -> tell(store.groups.reorder(result.order)) { null }

            is ReorderResult.Habits -> {
                val order = result.order + archived.map { it.id }
                tell(store.habits.arrange(order, result.groupOf)) { null }
            }
        }
    }

    private suspend fun tick(snapshot: Snapshot, habit: HabitId, today: LocalDate) {
        val item = snapshot.dayView(today).items.firstOrNull { it.habit.id == habit } ?: return
        if (!isFinished(item.habit.kind, item.value)) {
            tell(store.logEntry(habit, today, TICKED)) { null }
            return
        }
        tell(store.clearEntry(habit, today)) { entry ->
            entry?.takeIf { it.note.trimWhiteSpace().isNotEmpty() }?.let {
                cleared = it
                TilesNotice.Cleared(item.habit.name)
            }
        }
    }

    private suspend fun undo() {
        val entry = cleared ?: return
        cleared = null
        tell(store.logEntry(entry.habitId, entry.day, entry.value, entry.note)) { null }
    }
}

private val ReorderLine.key: String
    get() = when (this) {
        is ReorderLine.Heading -> groupKey(group.id)
        is ReorderLine.HabitLine -> habitKey(habit.id)
    }
