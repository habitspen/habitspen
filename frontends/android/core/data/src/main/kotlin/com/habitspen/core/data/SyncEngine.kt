package com.habitspen.core.data

import com.habitspen.core.model.StoredSession
import com.habitspen.core.network.ApiFailure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlin.time.toKotlinDuration
import java.time.Duration as JavaDuration

/** How long after the last change it goes up by itself. */
internal val AFTER_A_CHANGE: Duration = 800.milliseconds
private val WHILE_OPEN = 1.minutes
private val DEFAULT_WAIT = 30.seconds
private const val SECONDS_A_MINUTE = 60

/**
 * Decides when a round runs and keeps what the screens see of it (stage-e-sync.md §3). Everything
 * here happens on the store's one writing thread, so nothing needs a lock.
 */
internal class SyncEngine(
    private val scope: CoroutineScope,
    private val parts: RoundParts,
    private val afterAChange: Duration,
    private val onRefused: suspend (session: StoredSession, accountDeleted: Boolean) -> Unit,
) {
    private val mutableStatus = MutableStateFlow(SyncStatus())
    private var held = HeldBack()
    private var isAppOpen = false
    private var isAskedAgain = false
    private var wentWell = false
    private var waitUntil: Instant? = null
    private var round: Job? = null
    private var afterChange: Job? = null
    private var whileOpen: Job? = null
    private var afterWait: Job? = null

    val status: StateFlow<SyncStatus> = mutableStatus.asStateFlow()

    /** Begins with a new sign-in: at once, and then as long as the app is open. */
    fun start(firstDownload: Boolean) {
        stop()
        mutableStatus.value = SyncStatus(running = true, firstDownload = firstDownload, downloading = firstDownload)
        if (isAppOpen) repeatWhileOpen()
        begin(isManual = false)
    }

    /** Goes on with the sign-in found at the start of the app, if a person opened it. */
    fun resume() {
        stop()
        if (isAppOpen) appOpened()
    }

    fun stop() {
        for (job in listOf(round, afterChange, whileOpen, afterWait)) job?.cancel()
        round = null
        afterChange = null
        whileOpen = null
        afterWait = null
        isAskedAgain = false
        waitUntil = null
        held = HeldBack()
        mutableStatus.value = SyncStatus()
    }

    fun appOpened() {
        isAppOpen = true
        if (parts.sessions.current == null) return
        if (!status.value.updateRequired) repeatWhileOpen()
        begin(isManual = false)
    }

    fun appLeft() {
        isAppOpen = false
        whileOpen?.cancel()
        whileOpen = null
    }

    /** Something changed on the phone: it goes up shortly after the last change. */
    fun changed() {
        if (parts.sessions.current == null || status.value.updateRequired) return
        afterChange?.cancel()
        afterChange = scope.launch {
            delay(afterAChange)
            begin(isManual = false)
        }
    }

    /** Runs one round to its end. Answers whether it went well. */
    suspend fun syncNow(): Boolean {
        held.tryAgain()
        val job = begin(isManual = true) ?: return false
        job.join()
        return wentWell
    }

    fun dismissRefused() {
        mutableStatus.update { it.copy(refused = null) }
    }

    /** Null when nothing began: signed out, told to wait, or a round is already under way. */
    private fun begin(isManual: Boolean): Job? {
        val session = parts.sessions.current ?: return null
        val left = waitUntil?.let { JavaDuration.between(parts.clock.instant(), it).toKotlinDuration() }
        if (left != null && left.isPositive()) {
            mutableStatus.update {
                it.copy(problem = "The server asked to wait. Syncing again in ${inWords(left)}.", offline = false)
            }
            return null
        }
        if (round != null) {
            isAskedAgain = true
            return null
        }
        mutableStatus.update { it.copy(running = true, downloadedRows = 0) }
        wentWell = false
        return scope.launch {
            wentWell = goThrough(session, isManual)
            round = null
            val goAgain = isAskedAgain && wentWell
            isAskedAgain = false
            if (goAgain) changed()
        }.also { round = it }
    }

    private suspend fun goThrough(session: StoredSession, isManual: Boolean): Boolean {
        val end = SyncRound(turns = RoundTurns(parts, session), held = held, tell = ::show).run()
        // What a round that broke off had already saved is shown too.
        if (parts.publishing.isWaiting) parts.gate.tryTurn { parts.publishing.by(Writing.SYNC) { } }
        mutableStatus.update {
            it.copy(running = false, firstDownload = false, downloading = false, onlyOnThisPhone = held.lines())
        }
        when (end) {
            is RoundEnd.Done -> finished(end.refused, isManual)

            is RoundEnd.Failed -> failed(end.failure, session)

            RoundEnd.Broken -> mutableStatus.update {
                it.copy(problem = "Sync failed unexpectedly.", offline = false)
            }

            RoundEnd.Superseded -> Unit
        }
        return end is RoundEnd.Done
    }

    private fun show(news: RoundNews) {
        mutableStatus.update {
            it.copy(
                running = true,
                firstDownload = news.firstDownload,
                downloading = news.downloading,
                downloadedRows = news.rows,
            )
        }
    }

    private fun finished(refused: Refused, isManual: Boolean) {
        waitUntil = null
        afterWait?.cancel()
        afterWait = null
        mutableStatus.update {
            it.copy(
                lastSyncedAt = parts.clock.millis(),
                problem = null,
                offline = false,
                updateRequired = false,
                refused = refused.inWords() ?: it.refused.takeUnless { isManual },
            )
        }
        if (isAppOpen && whileOpen == null) repeatWhileOpen()
    }

    private fun failed(failure: ApiFailure, session: StoredSession) {
        // In a job of its own: ending a sign-in stops this round's.
        if (failure is ApiFailure.Unauthorized) {
            scope.launch { onRefused(session, failure.accountDeleted) }
            return
        }
        mutableStatus.update {
            it.copy(
                problem = failure.message,
                offline = failure is ApiFailure.Offline || failure is ApiFailure.Timeout,
                updateRequired = it.updateRequired || failure is ApiFailure.UpdateRequired,
            )
        }
        when (failure) {
            is ApiFailure.RateLimited -> waitFor(failure.retryAfter ?: DEFAULT_WAIT)

            is ApiFailure.UpdateRequired -> {
                whileOpen?.cancel()
                whileOpen = null
                afterChange?.cancel()
            }

            is ApiFailure.BadAddress,
            is ApiFailure.BadReply,
            is ApiFailure.NotHttps,
            is ApiFailure.Offline,
            is ApiFailure.Refused,
            is ApiFailure.Server,
            is ApiFailure.Timeout,
            is ApiFailure.Unauthorized,
            -> Unit
        }
    }

    private fun waitFor(time: Duration) {
        waitUntil = parts.clock.instant().plus(time.toJavaDuration())
        afterWait?.cancel()
        afterWait = scope.launch {
            delay(time)
            waitUntil = null
            begin(isManual = false)
        }
    }

    private fun repeatWhileOpen() {
        whileOpen?.cancel()
        whileOpen = scope.launch {
            while (true) {
                delay(WHILE_OPEN)
                begin(isManual = false)
            }
        }
    }
}

private fun Refused.inWords(): String? {
    if (count == 0) return null
    val changes = if (count == 1) "1 change" else "$count changes"
    val why = reason?.trimEndDot()?.let { ": $it." } ?: "."
    return "$changes couldn't be saved on the server$why"
}

private fun String.trimEndDot(): String = removeSuffix(".")

/** "1 second", "40 seconds", "3 minutes", rounded up. */
internal fun inWords(time: Duration): String {
    val seconds = time.inWholeSeconds + 1
    val minutes = (seconds + SECONDS_A_MINUTE - 1) / SECONDS_A_MINUTE
    return when {
        seconds == 1L -> "1 second"
        seconds < SECONDS_A_MINUTE -> "$seconds seconds"
        minutes == 1L -> "1 minute"
        else -> "$minutes minutes"
    }
}
