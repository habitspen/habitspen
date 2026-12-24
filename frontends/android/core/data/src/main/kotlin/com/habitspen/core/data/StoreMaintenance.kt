package com.habitspen.core.data

import com.habitspen.core.database.ExclusiveTurn
import com.habitspen.core.database.MetaKey
import com.habitspen.core.domain.limits.nextStamp
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.PaletteColor
import java.time.Clock

private const val MAIN_JOURNAL_NAME = "Journal"

// What a test can step into, in one holder.
internal class StoreHooks(
    val figures: FiguresHooks = FiguresHooks(),
    val steps: StoreStepHooks = StoreStepHooks(),
    val backup: BackupHooks = BackupHooks(),
)

internal class StoreStepHooks(
    val beforeWipePending: () -> Unit = {},
    val afterWipePending: () -> Unit = {},
    val afterWipeDelete: () -> Unit = {},
    val afterWipeVacuum: () -> Unit = {},
    val beforeStartGuestPending: () -> Unit = {},
    val afterStartGuestPending: () -> Unit = {},
    val afterStartGuestCommit: () -> Unit = {},
    val afterStartGuestVacuum: () -> Unit = {},
)

internal suspend fun ExclusiveTurn.hasValidRecoveryState(): Boolean = read {
    val mode = meta(MetaKey.MODE)
    val pending = meta(MetaKey.WIPE_PENDING)
    when (mode) {
        null -> pending == null || pending == WipeReason.START_WITHOUT_ACCOUNT.wire
        MODE_GUEST -> pending == null || pending == WipeReason.DELETE_GUEST_DATA.wire
        else -> false
    }
}

internal suspend fun ExclusiveTurn.finishPendingWipeOrVacuum() {
    val pendingWipe = read { meta(MetaKey.WIPE_PENDING) }
    if (pendingWipe != null) {
        bumpEpoch()
        tx {
            wipeKeepingSettings()
            meta.set(MetaKey.VACUUM_AFTER_WIPE, META_TRUE_ONE)
        }
        finishVacuumAndTruncate()
        return
    }
    if (read { meta(MetaKey.VACUUM_AFTER_WIPE) } == META_TRUE_ONE) {
        finishVacuumAndTruncate()
    }
}

internal suspend fun ExclusiveTurn.ensureGuestDefaults(clock: Clock, idGenerator: () -> String) {
    if (read { meta(MetaKey.MODE) } != MODE_GUEST) return
    val hasMain = read { journals().any { it.isMain } }
    val hasWelcome = read { meta(MetaKey.WELCOME_SEEN) != null }
    if (hasMain && hasWelcome) return
    tx {
        if (!hasMain) {
            journals.put(journal = buildMainJournal(clock, idGenerator), dirty = true)
        }
        if (!hasWelcome) {
            meta.set(MetaKey.WELCOME_SEEN, META_TRUE_ONE)
        }
    }
}

internal suspend fun ExclusiveTurn.verifyWipeAllowed(reason: WipeReason) {
    val storedMode = read { meta(MetaKey.MODE) }
    when (reason) {
        WipeReason.DELETE_GUEST_DATA -> check(storedMode == MODE_GUEST) {
            "WipeReason.DELETE_GUEST_DATA is allowed only in guest mode"
        }

        WipeReason.START_WITHOUT_ACCOUNT -> check(storedMode == null) {
            "WipeReason.START_WITHOUT_ACCOUNT is allowed only when signed out"
        }
    }
}

internal suspend fun ExclusiveTurn.performWipe(reason: WipeReason, stepHooks: StoreStepHooks) {
    bumpEpoch()
    stepHooks.beforeWipePending()
    tx { meta.set(MetaKey.WIPE_PENDING, reason.wire) }
    stepHooks.afterWipePending()
    tx {
        wipeKeepingSettings()
        meta.set(MetaKey.VACUUM_AFTER_WIPE, META_TRUE_ONE)
    }
    stepHooks.afterWipeDelete()
    val vacuumProblem = checkpointAndVacuum()
    stepHooks.afterWipeVacuum()
    if (vacuumProblem == null) clearVacuumMarker()
}

internal suspend fun ExclusiveTurn.performStartGuest(
    clock: Clock,
    idGenerator: () -> String,
    stepHooks: StoreStepHooks,
) {
    bumpEpoch()
    stepHooks.beforeStartGuestPending()
    tx { meta.set(MetaKey.WIPE_PENDING, WipeReason.START_WITHOUT_ACCOUNT.wire) }
    stepHooks.afterStartGuestPending()
    tx {
        wipeKeepingSettings()
        meta.set(MetaKey.WELCOME_SEEN, META_TRUE_ONE)
        meta.set(MetaKey.MODE, MODE_GUEST)
        meta.set(MetaKey.VACUUM_AFTER_WIPE, META_TRUE_ONE)
        journals.put(journal = buildMainJournal(clock, idGenerator), dirty = true)
    }
    stepHooks.afterStartGuestCommit()
    val vacuumProblem = checkpointAndVacuum()
    stepHooks.afterStartGuestVacuum()
    if (vacuumProblem == null) clearVacuumMarker()
}

internal fun buildMainJournal(clock: Clock, idGenerator: () -> String): Journal = Journal(
    id = JournalId(idGenerator()),
    name = MAIN_JOURNAL_NAME,
    color = PaletteColor.ORANGE,
    isMain = true,
    position = 0,
    updatedAt = nextStamp(nowMs = clock.millis(), previous = null),
)

private suspend fun ExclusiveTurn.clearVacuumMarker() {
    tx { meta.remove(MetaKey.VACUUM_AFTER_WIPE) }
    if (checkpointTruncate() != null) {
        tx { meta.set(MetaKey.VACUUM_AFTER_WIPE, META_TRUE_ONE) }
    }
}

private suspend fun ExclusiveTurn.finishVacuumAndTruncate() {
    val vacuumProblem = checkpointAndVacuum()
    if (vacuumProblem == null) clearVacuumMarker()
}
