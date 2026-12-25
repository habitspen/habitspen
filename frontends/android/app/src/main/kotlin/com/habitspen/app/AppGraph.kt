package com.habitspen.app

import android.content.Context
import com.habitspen.core.data.BackupFiles
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.ServerAccess
import com.habitspen.core.database.HabitsDb
import com.habitspen.core.model.SystemZoneClock
import com.habitspen.core.network.HabitsApi
import com.habitspen.core.reminders.Reminders
import com.habitspen.core.reminders.RingPreview
import com.habitspen.core.security.AppLock
import com.habitspen.core.security.DeviceAuthenticator
import com.habitspen.core.security.KeystoreSessionStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.time.Clock

private const val BYTES_PER_MIB = 1024L * 1024L
private const val FIGURE_BUDGET_DIVISOR = 16L
private const val MAX_FIGURE_BUDGET_BYTES = 16L * BYTES_PER_MIB
private const val MIN_FIGURE_BUDGET_BYTES = BYTES_PER_MIB

/**
 * Hand-written process-wide dependency graph (ADR 0004).
 *
 * Dispatchers are constructor defaults so detekt's InjectDispatcher rule stays happy
 * and tests can substitute test dispatchers directly. Constructing [AppGraph] touches no disk.
 */
class AppGraph(
    context: Context,
    dbFile: File,
    freeBytes: () -> Long,
    memoryClassMb: Int,
    importDir: File,
    clientName: String,
    allowPlainHttp: Boolean,
    val clock: Clock = SystemZoneClock,
    val io: CoroutineDispatcher = Dispatchers.IO,
    val default: CoroutineDispatcher = Dispatchers.Default,
    val writer: CoroutineDispatcher = io.limitedParallelism(1),
) {
    val db: HabitsDb = HabitsDb(file = dbFile, io = io, freeBytes = freeBytes)

    val figureBudgetBytes: Long = minOf(
        a = maxOf(a = memoryClassMb.toLong() * BYTES_PER_MIB / FIGURE_BUDGET_DIVISOR, b = MIN_FIGURE_BUDGET_BYTES),
        b = MAX_FIGURE_BUDGET_BYTES,
    )

    val store: HabitStore = HabitStore(
        db = db,
        clock = clock,
        writer = writer,
        figureBudgetBytes = figureBudgetBytes,
        backupFiles = BackupFiles(folder = importDir, freeBytes = freeBytes, io = io),
        server = ServerAccess(
            api = HabitsApi(
                // Made at the first request, so a guest's phone never makes one.
                client = lazy { HabitsApi.httpClient(allowPlainHttp) },
                clientName = clientName,
                allowPlainHttp = allowPlainHttp,
                io = io,
            ),
            // Stage E4 puts Android's encrypted store here; until then a sign-in lasts as long as the process.
            sessions = KeystoreSessionStore(context, io),
        ),
    )

    /** Lives as long as the process: for the reminders and the receivers that wake it. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + default)

    val reminders: Reminders = Reminders(context = context, store = store, clock = clock, scope = scope, io = io)

    val ringPreview: RingPreview = RingPreview(context = context, scope = scope, io = io)

    /** One of each for the process, so that a turned phone changes nothing about the lock. */
    val authenticator: DeviceAuthenticator = DeviceAuthenticator(context)

    val appLock: AppLock = AppLock(store = store, authenticator = authenticator)
}
