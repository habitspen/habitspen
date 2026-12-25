package com.habitspen.core.data

import com.habitspen.core.database.GateResult
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.WeekdayMask
import java.time.LocalDate
import java.time.LocalTime

/**
 * Outcome of a write operation against [HabitStore] (02 §5.2, stage-a.md §2.4).
 */
public sealed interface WriteResult<out T> {
    /** The change was committed to `habits.db` and reflected in [HabitStore.state]. */
    public data class Saved<out T>(
        /** Value saved or returned by the write. */
        val value: T,
    ) : WriteResult<T>

    /** Refused before touching storage: a limit, a name that isn't allowed, or days that can't change. */
    public data class Refused(
        /** What refused the write; its words come from `:core:ui`. */
        val problem: WriteProblem,
    ) : WriteResult<Nothing>

    /** SQLite failed during the write; the transaction rolled back and the snapshot is unchanged. */
    public data class Failed(
        /** Classified disk, corruption, or I/O problem. */
        val problem: OpenProblem,
    ) : WriteResult<Nothing> {
        /** True when the phone has no room left, which has its own message. */
        public val storageFull: Boolean
            get() = problem == OpenProblem.StorageFull
    }

    /** The target habit was deleted before this write reached its turn at the gate; nothing was written. */
    public data object Gone : WriteResult<Nothing>
}

/**
 * Parameters for creating a new habit through [HabitWrites.add], with Flutter's defaults
 * (stage-a.md §2.4).
 */
public data class NewHabit(
    /** Habit name (trimmed before saving). */
    val name: String,
    /** Logging mode (`CHECK`, `PERCENT`, or `AVOID`). */
    val kind: HabitKind,
    /** Scheduled weekdays starting from [startDate]. */
    val weekdays: WeekdayMask,
    /** First calendar day the habit can be due. */
    val startDate: LocalDate,
    /** Score weight (default [Importance.MEDIUM]). */
    val importance: Importance = Importance.MEDIUM,
    /** Optional description (trimmed before saving, default empty). */
    val description: String = "",
    /** Optional local reminder time (default none). */
    val reminderTime: LocalTime? = null,
    /** Tile colour key (default [ColorKey.BLUE]). */
    val color: ColorKey = ColorKey.BLUE,
    /** Habit icon key (default [IconKey.AUTOMATIC]). */
    val icon: IconKey = IconKey.AUTOMATIC,
    /** Today tile width (default [TileSize.COMPACT]). */
    val tileSize: TileSize = TileSize.COMPACT,
    /** Optional routine memberships (default none). */
    val routineIds: List<RoutineId> = emptyList(),
    /** Optional Group membership (default none). */
    val groupId: GroupId? = null,
)

internal fun <T> GateResult<WriteResult<T>>.toWriteResult(): WriteResult<T> = when (this) {
    is GateResult.Ok -> value
    is GateResult.Failed -> WriteResult.Failed(problem)
}

/**
 * Why the data on the phone may be deleted (04 §7, 04c §3). [HabitStore.wipe] takes the first; the
 * others come from [HabitStore.startGuest] and [HabitStore.account].
 */
public enum class WipeReason(
    /** Wire marker written to `meta.wipe_pending` while the wipe runs. */
    public val wire: String,
) {
    /** User confirmed deleting local guest data. */
    DELETE_GUEST_DATA("delete_guest_data"),

    /** Starting fresh without an account from the signed-out state. */
    START_WITHOUT_ACCOUNT("start_without_account"),

    /** The person logged out. */
    LOG_OUT("log_out"),

    /** The server said that the account is gone, or the person deleted it here. */
    ACCOUNT_DELETED("account_deleted"),

    /** Another account logged in. */
    OTHER_ACCOUNT("other_account"),

    /** A guest logged in and chose the account's data instead of the phone's. */
    USE_ONLY_MY_ACCOUNT("use_only_my_account"),
}
