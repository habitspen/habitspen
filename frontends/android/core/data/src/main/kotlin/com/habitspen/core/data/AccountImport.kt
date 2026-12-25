package com.habitspen.core.data

import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.network.ApiFailure
import com.habitspen.core.network.ApiResult
import com.habitspen.core.network.HabitsApi
import java.io.File

/** What importing a file into an account came to (04c §6). */
public sealed interface ImportOutcome {
    /** The account has it. */
    public data class Imported(
        /** False when it hasn't arrived on this phone yet; the next sync brings it. */
        val isSynced: Boolean,
    ) : ImportOutcome

    /** The account would hold too much. Nothing was sent. */
    public data class OverLimit(
        /** Which limit. */
        val refusal: LimitRefusal,
    ) : ImportOutcome

    /** Nothing was imported. */
    public data class Refused(
        /** Why, ready to show. */
        val message: String,
    ) : ImportOutcome

    /**
     * The file was sent and no answer came back: it may have been imported. The phone has synced
     * meanwhile, if it could; the person looks before importing the file again.
     */
    public data object Unknown : ImportOutcome

    /** The file isn't waiting any more. */
    public data object Gone : ImportOutcome
}

/** Sends a written import request, once (04c §6). */
internal class AccountImport(
    private val api: HabitsApi,
    private val sessions: Sessions,
    private val modes: ModeChanges,
    private val engine: SyncEngine,
) {
    suspend fun send(request: File): ImportOutcome {
        val session = sessions.current ?: return ImportOutcome.Refused(SIGNED_OUT)
        val answer = api.imports.import(session, request)
        return when (val result = answer.result) {
            is ApiResult.Ok -> ImportOutcome.Imported(isSynced = engine.syncNow())

            is ApiResult.Failed -> {
                val failure = result.failure
                if (failure is ApiFailure.Unauthorized) modes.refused(session, failure.accountDeleted)
                if (answer.sent && failure.leavesDoubt()) {
                    engine.syncNow()
                    ImportOutcome.Unknown
                } else {
                    ImportOutcome.Refused(failure.message)
                }
            }
        }
    }

    /** False when the server itself said no. */
    private fun ApiFailure.leavesDoubt(): Boolean = when (this) {
        is ApiFailure.Offline, is ApiFailure.Timeout, is ApiFailure.Server, is ApiFailure.BadReply -> true

        is ApiFailure.NotHttps,
        is ApiFailure.BadAddress,
        is ApiFailure.Unauthorized,
        is ApiFailure.UpdateRequired,
        is ApiFailure.RateLimited,
        is ApiFailure.Refused,
        -> false
    }

    private companion object {
        const val SIGNED_OUT = "You were signed out. Log in again to keep syncing."
    }
}
