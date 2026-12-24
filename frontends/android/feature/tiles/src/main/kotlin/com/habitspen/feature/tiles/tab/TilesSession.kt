package com.habitspen.feature.tiles.tab

import com.habitspen.core.data.Snapshot
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.HabitId

/** Which sheet was asked for; what it says is read from the store each time. */
internal sealed interface SheetRequest {
    data object MoveTo : SheetRequest

    data object NewGroup : SheetRequest

    data class EditGroup(val group: GroupId, val confirmDelete: Boolean) : SheetRequest
}

/** What the tab remembers itself, beside what the store holds. */
internal data class TilesSession(
    val segment: TilesSegment = TilesSegment.HABITS,
    val mode: TilesMode = TilesMode.BROWSE,
    val selected: Set<HabitId> = emptySet(),
    val archivedOpen: Boolean = false,
    val sheet: SheetRequest? = null,
    val notice: Noticed? = null,
    val noticeCount: Int = 0,
) {
    fun telling(notice: TilesNotice): TilesSession =
        copy(notice = Noticed(id = noticeCount + 1, notice = notice), noticeCount = noticeCount + 1)

    /** How [event] changes the tab itself; what it writes is [TilesWrites]' part. */
    fun after(event: TilesEvent): TilesSession = when (event) {
        is TilesEvent.Show -> if (event.segment == TilesSegment.HABITS) {
            copy(segment = event.segment)
        } else {
            browsing().copy(segment = event.segment)
        }

        TilesEvent.ToggleGrouping -> switching(TilesMode.GROUPING)

        TilesEvent.ToggleReorder -> switching(TilesMode.REORDERING)

        TilesEvent.LeaveModes -> browsing()

        is TilesEvent.Select -> copy(
            selected = if (event.habit in selected) selected - event.habit else selected + event.habit,
        )

        TilesEvent.ToggleArchived -> copy(archivedOpen = !archivedOpen)

        TilesEvent.AskMove -> copy(sheet = SheetRequest.MoveTo)

        TilesEvent.AskNewGroup -> copy(sheet = SheetRequest.NewGroup)

        is TilesEvent.EditGroup -> copy(sheet = SheetRequest.EditGroup(event.group, confirmDelete = false))

        TilesEvent.AskDeleteGroup -> confirming(true)

        TilesEvent.KeepGroup -> confirming(false)

        TilesEvent.CloseSheet,
        TilesEvent.DeleteGroup,
        is TilesEvent.MoveTo,
        is TilesEvent.CreateGroup,
        is TilesEvent.RenameGroup,
        -> copy(sheet = null)

        is TilesEvent.NoticeShown -> if (notice?.id == event.id) copy(notice = null) else this

        TilesEvent.CameIntoView,
        is TilesEvent.Fold,
        is TilesEvent.Restore,
        is TilesEvent.DropRow,
        is TilesEvent.StepHabit,
        is TilesEvent.StepGroup,
        is TilesEvent.Tick,
        TilesEvent.UndoClear,
        -> this
    }

    /** [event] answers a sheet that is already closed: a second tap while it slid away. */
    fun isTooLate(event: TilesEvent): Boolean {
        val moves = event is TilesEvent.MoveTo && sheet != SheetRequest.MoveTo
        val creates = event is TilesEvent.CreateGroup && sheet != SheetRequest.NewGroup
        val edits = event is TilesEvent.RenameGroup || event == TilesEvent.DeleteGroup
        return moves || creates || (edits && sheet !is SheetRequest.EditGroup)
    }

    private fun browsing(): TilesSession = copy(mode = TilesMode.BROWSE, selected = emptySet())

    private fun switching(to: TilesMode): TilesSession =
        browsing().copy(mode = if (mode == to) TilesMode.BROWSE else to)

    private fun confirming(on: Boolean): TilesSession {
        val editing = sheet as? SheetRequest.EditGroup ?: return this
        return copy(sheet = editing.copy(confirmDelete = on))
    }

    /** [content] with the tab's own state laid over it. */
    fun over(content: TilesUiState, snapshot: Snapshot): TilesUiState = content.copy(
        segment = segment,
        mode = mode,
        selected = activeSelection(snapshot),
        archivedOpen = archivedOpen,
        sheet = sheetFor(snapshot),
        notice = notice,
    )

    /** The selected habits that are still active. */
    fun activeSelection(snapshot: Snapshot): Set<HabitId> = snapshot.habits
        .filter { !it.isArchived && it.id in selected }
        .mapTo(LinkedHashSet()) { it.id }

    private fun sheetFor(snapshot: Snapshot): TilesSheet? = when (val asked = sheet) {
        null -> null

        SheetRequest.MoveTo -> TilesSheet.MoveTo(activeSelection(snapshot).size, snapshot.groups)

        SheetRequest.NewGroup -> TilesSheet.NewGroup(snapshot.groups)

        is SheetRequest.EditGroup -> snapshot.groups.firstOrNull { it.id == asked.group }?.let { group ->
            TilesSheet.EditGroup(
                group = group,
                habitCount = snapshot.habits.count { it.groupId == group.id },
                groups = snapshot.groups,
                confirmDelete = asked.confirmDelete,
            )
        }
    }
}
