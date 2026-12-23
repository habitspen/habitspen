package com.habitspen.core.data

import com.habitspen.core.database.RoutineRow
import com.habitspen.core.database.WriteGate
import com.habitspen.core.database.WriteTx
import com.habitspen.core.domain.limits.checkNewRoutine
import com.habitspen.core.domain.limits.nextPosition
import com.habitspen.core.domain.limits.nextStamp
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.trimWhiteSpace
import java.time.Clock

/**
 * The writes on routines (`stage-b.md §9.1`): which habits a routine holds is kept on the habits,
 * so a save stamps only the habits whose membership changes, as Flutter does (TL-08).
 */
public class RoutineWrites internal constructor(
    private val gate: WriteGate,
    private val clock: Clock,
    private val newId: () -> String,
) {
    /** Adds a routine holding [habits] at the end of the routines, after the limit of 128. */
    public suspend fun add(new: NewRoutine, habits: Set<HabitId>): WriteResult<Routine> = gate.tryTurn {
        val existing = reads.routines()
        val refusal = checkNewRoutine(liveRoutines = existing.size)
        if (refusal != null) {
            return@tryTurn WriteResult.Refused(refusal)
        }
        val routine = Routine(
            id = RoutineId(newId()),
            name = new.name.trimWhiteSpace(),
            color = new.color,
            position = nextPosition(existing.map { it.position }),
            time = new.time,
            icon = new.icon,
            ringDays = new.ringDays,
            sound = new.sound,
            vibration = new.vibration,
            updatedAt = nextStamp(nowMs = clock.millis(), previous = null),
        )
        routines.put(routine = routine, dirty = true)
        setMembers(routine = routine.id, members = habits)
        WriteResult.Saved(routine)
    }.toWriteResult()

    /** Saves what changed; [habits] is `null` when the person left the routine's habits alone. */
    public suspend fun save(id: RoutineId, edit: RoutineEdit, habits: Set<HabitId>?): WriteResult<Routine> =
        gate.tryTurn {
            val stored = liveRoutine(id) ?: return@tryTurn WriteResult.Gone
            val edited = patched(stored, edit)
            val saved = if (edited == stored) {
                stored
            } else {
                edited.copy(updatedAt = nextStamp(nowMs = clock.millis(), previous = stored.updatedAt))
                    .also { routines.put(routine = it, dirty = true) }
            }
            if (habits != null) {
                setMembers(routine = id, members = habits)
            }
            WriteResult.Saved(saved)
        }.toWriteResult()

    /**
     * Deletes the routine: its habits stay without it and journal entries lose their link to it.
     * Returns the routine as it was.
     */
    public suspend fun delete(id: RoutineId): WriteResult<Routine> = gate.tryTurn {
        val stored = liveRoutine(id) ?: return@tryTurn WriteResult.Gone
        val stamp = nextStamp(nowMs = clock.millis(), previous = stored.updatedAt)
        routines.put(row = RoutineRow.deletion(id = id, updatedAt = stamp), dirty = true)
        setMembers(routine = id, members = emptySet())
        for (row in journalEntries.linkedTo(id)) {
            val unlinked = row.copy(
                categoryId = null,
                updatedAt = nextStamp(nowMs = clock.millis(), previous = row.updatedAt),
            )
            journalEntries.put(row = unlinked, dirty = true)
        }
        WriteResult.Saved(stored)
    }.toWriteResult()

    private fun patched(stored: Routine, edit: RoutineEdit): Routine = stored.copy(
        name = edit.name?.trimWhiteSpace() ?: stored.name,
        color = edit.color ?: stored.color,
        time = if (edit.time == null) stored.time else edit.time.to,
        icon = edit.icon ?: stored.icon,
        ringDays = edit.ringDays ?: stored.ringDays,
        sound = edit.sound ?: stored.sound,
        vibration = edit.vibration ?: stored.vibration,
    )

    private fun WriteTx.setMembers(routine: RoutineId, members: Set<HabitId>) {
        for (habit in reads.habits().items) {
            val wanted = habit.id in members
            if (wanted == (routine in habit.routineIds)) continue
            val ids = if (wanted) habit.routineIds + routine else habit.routineIds - routine
            val stamp = nextStamp(nowMs = clock.millis(), previous = habit.updatedAt)
            habits.put(habit = habit.copy(routineIds = ids, updatedAt = stamp), dirty = true)
        }
    }
}

private fun WriteTx.liveRoutine(id: RoutineId): Routine? = reads.routines().firstOrNull { it.id == id }
