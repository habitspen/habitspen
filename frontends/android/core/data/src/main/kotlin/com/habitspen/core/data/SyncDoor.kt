package com.habitspen.core.data

import com.habitspen.core.database.GateResult
import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.tryReadOnReader
import com.habitspen.core.database.unsent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the screens see and ask of the sync. Signed out and as a guest, nothing here does anything. */
public class SyncDoor internal constructor(
    private val engine: SyncEngine,
    private val scope: CoroutineScope,
    db: HabitsDb,
    commits: StateFlow<Long>,
) {
    /** How the sync is doing. */
    public val status: StateFlow<SyncStatus> = engine.status

    /** How many changes wait to go up. Counted only while somebody looks. */
    public val pendingChanges: Flow<Int> = commits
        .mapNotNull { (db.tryReadOnReader { unsent.count() } as? GateResult.Ok)?.value }
        .distinctUntilChanged()

    /** Syncs at once and answers whether it went well; [status] says why not. */
    public suspend fun syncNow(): Boolean = withContext(scope.coroutineContext.minusKey(Job)) {
        engine.syncNow()
    }

    /** The app is in front: a round at once, then one every minute. */
    public fun appOpened() {
        scope.launch { engine.appOpened() }
    }

    /** The app is no longer in front. */
    public fun appLeft() {
        scope.launch { engine.appLeft() }
    }

    /** The person has read what was refused. */
    public fun dismissRefused() {
        scope.launch { engine.dismissRefused() }
    }
}
