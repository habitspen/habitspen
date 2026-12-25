package com.habitspen.feature.auth.parts

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration

private const val SECOND_MS = 1_000L
private const val MINUTE = 60
private const val HOUR = 3_600
private const val TRY_AGAIN_NOW = "You can try again now."

private val TRY_AGAIN_IN = Regex("""\bTry again in (?:about )?[^.]+\.?""", RegexOption.IGNORE_CASE)
private val WAIT_A_MOMENT = Regex("""\bWait a moment and try again\.?""", RegexOption.IGNORE_CASE)

/** A button's timer: "60s", "1m 01s", "1h 02m 05s" (`core/cooldown.dart`). */
internal fun formatCountdown(seconds: Int): String {
    val left = seconds.coerceAtLeast(0)
    if (left <= MINUTE) return "${left}s"
    val hours = left / HOUR
    val minutes = left % HOUR / MINUTE
    val rest = (left % MINUTE).toString().padStart(2, '0')
    if (hours > 0) return "${hours}h ${minutes.toString().padStart(2, '0')}m ${rest}s"
    return "${minutes}m ${rest}s"
}

/** The same wait inside a sentence: "45 seconds", "1m 30s". */
internal fun formatCountdownWords(seconds: Int): String = when {
    seconds <= 1 -> "1 second"
    seconds < MINUTE -> "$seconds seconds"
    else -> formatCountdown(seconds)
}

/**
 * The server's [message] with its fixed wait ("Try again in 1 minute.") replaced by the time that
 * is left. A refusal that names a date stays as it is.
 */
internal fun formatRateLimitMessage(message: String, remainingSeconds: Int): String {
    if (remainingSeconds <= 0) return TRY_AGAIN_NOW
    val live = "Try again in ${formatCountdownWords(remainingSeconds)}."
    val pattern = listOf(TRY_AGAIN_IN, WAIT_A_MOMENT).firstOrNull { it.containsMatchIn(message) }
    return pattern?.replaceFirst(input = message, replacement = Regex.escapeReplacement(live)) ?: message
}

/**
 * A wait that counts to a moment on [clock], so that leaving the app neither stops nor stretches it.
 * [onTick] hears the seconds left, and zero once when the wait has run out.
 */
internal class Cooldown(
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val onTick: (secondsLeft: Int) -> Unit,
) {
    private var startedAt = clock.instant()
    private var total = 0
    private var ticks = 0
    private var ticking: Job? = null

    /** The seconds left; zero when nothing waits. */
    var secondsLeft: Int = 0
        private set

    fun start(seconds: Int) {
        stop()
        if (seconds <= 0) return
        startedAt = clock.instant()
        total = seconds
        ticks = 0
        show(seconds)
        ticking = scope.launch {
            while (secondsLeft > 0) {
                delay(SECOND_MS)
                ticks++
                sync()
            }
        }
    }

    /** Looks at the clock again, for example on coming back to the app. */
    fun sync() {
        if (secondsLeft == 0) return
        val byClock = Duration.between(startedAt, clock.instant()).seconds.coerceAtLeast(0)
        val left = (total - maxOf(a = ticks.toLong(), b = byClock)).coerceAtLeast(0).toInt()
        if (left != secondsLeft) show(left)
    }

    /** Ends the wait without saying so: [onTick] hears nothing. */
    fun stop() {
        ticking?.cancel()
        ticking = null
        secondsLeft = 0
    }

    private fun show(left: Int) {
        secondsLeft = left
        onTick(left)
    }
}
